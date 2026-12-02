package it.lumontech.ctd.calendar;

import it.lumontech.ctd.calendar.CalendarDtos.*;
import it.lumontech.ctd.common.AppProperties;
import it.lumontech.ctd.common.BusinessException;
import it.lumontech.ctd.common.NotFoundException;
import it.lumontech.ctd.mail.MailService;
import it.lumontech.ctd.mail.MailService.IcsAttachment;
import it.lumontech.ctd.tenant.TenantContext;
import it.lumontech.ctd.user.AppUserRepository;
import it.lumontech.ctd.user.Membership;
import it.lumontech.ctd.user.MembershipRepository;
import it.lumontech.ctd.user.TenantRole;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Calendario condiviso del tenant con inviti e promemoria via email. */
@Service
public class CalendarService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter HUMAN = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy 'alle' HH:mm", Locale.ITALIAN)
            .withZone(ZoneId.of("Europe/Rome"));

    /** Chi agisce sul calendario: un utente della web app oppure un'integrazione via API. */
    public record Actor(UUID userId, String name, String email, TenantRole role) {
        boolean canManageAll() {
            return role != null && role.atLeast(TenantRole.ADMIN);
        }
    }

    private final CalendarEventRepository events;
    private final EventAttendeeRepository attendees;
    private final AppUserRepository users;
    private final MembershipRepository memberships;
    private final MailService mail;
    private final AppProperties props;

    public CalendarService(CalendarEventRepository events, EventAttendeeRepository attendees, AppUserRepository users,
                           MembershipRepository memberships, MailService mail, AppProperties props) {
        this.memberships = memberships;
        this.events = events;
        this.attendees = attendees;
        this.users = users;
        this.mail = mail;
        this.props = props;
    }

    @Transactional(readOnly = true)
    public List<EventView> list(Actor actor, Instant from, Instant to) {
        if (Duration.between(from, to).toDays() > 400) {
            throw new BusinessException("Intervallo massimo 400 giorni");
        }
        return events.findInRange(from, to).stream()
                .filter(e -> visibleTo(e, actor))
                .map(e -> view(e, actor))
                .toList();
    }

    @Transactional(readOnly = true)
    public EventView get(Actor actor, UUID id) {
        CalendarEvent e = load(id);
        if (!visibleTo(e, actor)) throw new NotFoundException("Evento non trovato");
        return view(e, actor);
    }

    @Transactional
    public EventView create(Actor actor, EventInput in) {
        validate(in);
        CalendarEvent e = new CalendarEvent();
        e.setOrganizerId(actor.userId());
        e.setOrganizerName(actor.name());
        e.setOrganizerEmail(actor.email());
        apply(e, in);
        syncAttendees(e, wantedAttendees(e, in));
        events.save(e);
        if (!Boolean.FALSE.equals(in.notifyAttendees())) {
            notify(e, "REQUEST", "Invito: " + e.getTitle(), e.getAttendees());
        }
        return view(e, actor);
    }

    @Transactional
    public EventView update(Actor actor, UUID id, EventInput in) {
        validate(in);
        CalendarEvent e = editable(actor, id);
        if (e.isCancelled()) throw new BusinessException("L'evento è annullato");
        Set<String> before = emails(e.getAttendees());
        apply(e, in);
        List<EventAttendee> removed = syncAttendees(e, wantedAttendees(e, in));
        e.bumpSequence();
        if (!Boolean.FALSE.equals(in.notifyAttendees())) {
            List<EventAttendee> changed = e.getAttendees();
            notify(e, "REQUEST", (before.isEmpty() ? "Invito: " : "Aggiornato: ") + e.getTitle(), changed);
            notify(e, "CANCEL", "Annullato per te: " + e.getTitle(), removed);
        }
        e.setReminderSentAt(null);
        return view(e, actor);
    }

    @Transactional
    public void cancel(Actor actor, UUID id) {
        CalendarEvent e = editable(actor, id);
        if (e.isCancelled()) return;
        e.setCancelled(true);
        e.bumpSequence();
        notify(e, "CANCEL", "Annullato: " + e.getTitle(), e.getAttendees());
    }

    @Transactional
    public void delete(Actor actor, UUID id) {
        CalendarEvent e = editable(actor, id);
        if (!e.isCancelled()) {
            e.bumpSequence();
            notify(e, "CANCEL", "Annullato: " + e.getTitle(), e.getAttendees());
        }
        events.delete(e);
    }

    /** Risposta all'invito di un utente loggato (deve essere tra i partecipanti). */
    @Transactional
    public EventView respond(Actor actor, UUID id, AttendeeStatus status) {
        CalendarEvent e = load(id);
        EventAttendee a = e.getAttendees().stream()
                .filter(x -> x.getEmail().equalsIgnoreCase(actor.email()))
                .findFirst()
                .orElseThrow(() -> new BusinessException("Non sei tra i partecipanti"));
        a.setStatus(status);
        notifyOrganizer(e, a);
        return view(e, actor);
    }

    /** Risposta dal link email: il chiamante deve impostare TenantContext.ROOT. */
    @Transactional
    public Optional<String> respondByToken(String token, AttendeeStatus status) {
        return attendees.findByRsvpToken(token).map(a -> {
            a.setStatus(status);
            notifyOrganizer(a.getEvent(), a);
            return a.getEvent().getTitle();
        });
    }

    @Transactional(readOnly = true)
    public String exportIcs(Actor actor, Instant from, Instant to) {
        List<CalendarEvent> list = events.findInRange(from, to).stream().filter(e -> visibleTo(e, actor)).toList();
        return IcsBuilder.feed(list, domain());
    }

    // ---- promemoria (chiamato dal job con TenantContext.ROOT) ----

    @Transactional
    public int sendDueReminders(Instant now) {
        int sent = 0;
        for (CalendarEvent e : events.findPendingReminders(now, now.plus(Duration.ofDays(7)))) {
            Instant due = e.getStartAt().minus(Duration.ofMinutes(e.getReminderMinutes()));
            if (due.isAfter(now)) continue;
            List<String> to = new ArrayList<>(emails(e.getAttendees()));
            if (!to.contains(e.getOrganizerEmail())) to.add(e.getOrganizerEmail());
            mail.send(to, "Promemoria: " + e.getTitle(), body(e, "Promemoria per l'evento", null), null);
            e.setReminderSentAt(now);
            sent++;
        }
        return sent;
    }

    // ---- interni ----

    private void validate(EventInput in) {
        if (!in.endAt().isAfter(in.startAt())) {
            throw new BusinessException("La fine deve essere successiva all'inizio");
        }
    }

    private void apply(CalendarEvent e, EventInput in) {
        e.setTitle(in.title().trim());
        e.setDescription(blankToNull(in.description()));
        e.setLocation(blankToNull(in.location()));
        e.setStartAt(in.startAt());
        e.setEndAt(in.endAt());
        e.setAllDay(in.allDay());
        EventAudience audience = in.audience() != null ? in.audience()
                : in.visibility() == EventVisibility.PRIVATE ? EventAudience.PEOPLE : EventAudience.ALL;
        e.setAudience(audience);
        e.setVisibility(audience == EventAudience.ALL ? EventVisibility.SHARED : EventVisibility.PRIVATE);
        e.setColor(blankToNull(in.color()));
        e.setReminderMinutes(in.reminderMinutes());
    }

    /**
     * Partecipanti richiesti: con ALL tutti i membri attivi del tenant, con PEOPLE solo i membri scelti;
     * in entrambi i casi più gli eventuali indirizzi esterni. L'organizzatore non è invitato a sé stesso.
     */
    private List<AttendeeInput> wantedAttendees(CalendarEvent e, EventInput in) {
        Set<UUID> chosen = in.memberIds() == null ? Set.of() : new HashSet<>(in.memberIds());
        boolean all = e.getAudience() == EventAudience.ALL;
        List<AttendeeInput> out = new ArrayList<>();
        UUID tenant = TenantContext.require();
        for (Membership m : memberships.findByTenantIdOrderByUserFullNameAsc(tenant)) {
            var u = m.getUser();
            if (!u.isEnabled() || u.getEmail().equalsIgnoreCase(e.getOrganizerEmail())) continue;
            if (all || chosen.contains(u.getId())) out.add(new AttendeeInput(u.getEmail(), u.getFullName()));
        }
        if (in.attendees() != null) out.addAll(in.attendees());
        return out;
    }

    /** Allinea i partecipanti alla lista richiesta; restituisce quelli rimossi. */
    private List<EventAttendee> syncAttendees(CalendarEvent e, List<AttendeeInput> wanted) {
        Map<String, AttendeeInput> byEmail = new LinkedHashMap<>();
        if (wanted != null) {
            wanted.forEach(a -> byEmail.putIfAbsent(a.email().trim().toLowerCase(), a));
        }
        List<EventAttendee> removed = new ArrayList<>();
        e.getAttendees().removeIf(a -> {
            boolean drop = !byEmail.containsKey(a.getEmail());
            if (drop) removed.add(a);
            return drop;
        });
        Set<String> existing = emails(e.getAttendees());
        byEmail.forEach((email, in) -> {
            if (existing.contains(email)) return;
            UUID userId = users.findByEmailIgnoreCase(email).map(u -> u.getId()).orElse(null);
            e.getAttendees().add(new EventAttendee(e, email, blankToNull(in.name()), userId, token()));
        });
        return removed;
    }

    private void notify(CalendarEvent e, String method, String subject, List<EventAttendee> recipients) {
        String ics = IcsBuilder.invitation(e, method, domain());
        for (EventAttendee a : recipients) {
            if (a.getEmail().equalsIgnoreCase(e.getOrganizerEmail())) continue;
            String links = "CANCEL".equals(method) ? null : rsvpLinks(a);
            mail.send(List.of(a.getEmail()), subject, body(e, subject, links), new IcsAttachment(method, ics));
        }
    }

    private void notifyOrganizer(CalendarEvent e, EventAttendee a) {
        String who = a.getName() == null ? a.getEmail() : a.getName();
        String label = switch (a.getStatus()) {
            case ACCEPTED -> "ha accettato";
            case DECLINED -> "ha rifiutato";
            case TENTATIVE -> "ha risposto forse a";
            case NEEDS_ACTION -> "deve ancora rispondere a";
        };
        mail.send(e.getOrganizerEmail(), who + " " + label + " \"" + e.getTitle() + "\"",
                "<p>" + MailService.escape(who) + " " + label + " <b>" + MailService.escape(e.getTitle()) + "</b>.</p>");
    }

    private String rsvpLinks(EventAttendee a) {
        String base = props.publicUrl() + "/api/public/rsvp/" + a.getRsvpToken() + "?status=";
        return "<p><a href=\"" + base + "ACCEPTED\">Accetto</a> · <a href=\"" + base + "TENTATIVE\">Forse</a> · "
                + "<a href=\"" + base + "DECLINED\">Rifiuto</a></p>";
    }

    private String body(CalendarEvent e, String heading, String links) {
        StringBuilder sb = new StringBuilder("<h3>").append(MailService.escape(heading)).append("</h3>")
                .append("<p><b>").append(MailService.escape(e.getTitle())).append("</b><br>")
                .append(e.isAllDay() ? "Tutto il giorno" : HUMAN.format(e.getStartAt()));
        if (e.getLocation() != null) sb.append("<br>").append(MailService.escape(e.getLocation()));
        sb.append("<br>Organizzatore: ").append(MailService.escape(e.getOrganizerName())).append("</p>");
        if (e.getDescription() != null) sb.append("<p>").append(MailService.escape(e.getDescription())).append("</p>");
        if (links != null) sb.append(links);
        return sb.toString();
    }

    private CalendarEvent load(UUID id) {
        return events.findById(id).orElseThrow(() -> new NotFoundException("Evento non trovato"));
    }

    private CalendarEvent editable(Actor actor, UUID id) {
        CalendarEvent e = load(id);
        if (!visibleTo(e, actor)) throw new NotFoundException("Evento non trovato");
        if (!canEdit(e, actor)) throw new BusinessException("Solo l'organizzatore o un amministratore può modificare l'evento");
        return e;
    }

    private static boolean canEdit(CalendarEvent e, Actor actor) {
        return actor.canManageAll() || Objects.equals(e.getOrganizerId(), actor.userId());
    }

    private static boolean visibleTo(CalendarEvent e, Actor actor) {
        if (e.getAudience() == EventAudience.ALL || actor.canManageAll()) return true;
        if (Objects.equals(e.getOrganizerId(), actor.userId())) return true;
        return actor.email() != null && e.getAttendees().stream().anyMatch(a -> a.getEmail().equalsIgnoreCase(actor.email()));
    }

    private static EventView view(CalendarEvent e, Actor actor) {
        AttendeeStatus mine = actor.email() == null ? null : e.getAttendees().stream()
                .filter(a -> a.getEmail().equalsIgnoreCase(actor.email()))
                .map(EventAttendee::getStatus).findFirst().orElse(null);
        return new EventView(e.getId(), e.getTitle(), e.getDescription(), e.getLocation(), e.getStartAt(), e.getEndAt(),
                e.isAllDay(), e.getVisibility(), e.getAudience(), e.getColor(), e.getOrganizerId(), e.getOrganizerName(),
                e.getOrganizerEmail(), e.getReminderMinutes(), e.isCancelled(), canEdit(e, actor), mine,
                e.getAttendees().stream().map(AttendeeView::of).toList(), e.getCreatedAt(), e.getUpdatedAt());
    }

    private static Set<String> emails(List<EventAttendee> list) {
        Set<String> s = new LinkedHashSet<>();
        list.forEach(a -> s.add(a.getEmail()));
        return s;
    }

    private String domain() {
        try {
            String host = URI.create(props.publicUrl()).getHost();
            return host == null ? "ctd.local" : host;
        } catch (Exception ex) {
            return "ctd.local";
        }
    }

    private static String token() {
        byte[] b = new byte[24];
        RANDOM.nextBytes(b);
        return HexFormat.of().formatHex(b);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
