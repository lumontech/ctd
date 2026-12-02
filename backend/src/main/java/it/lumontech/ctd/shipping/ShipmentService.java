package it.lumontech.ctd.shipping;

import it.lumontech.ctd.channel.Channel;
import it.lumontech.ctd.common.BusinessException;
import it.lumontech.ctd.common.NotFoundException;
import it.lumontech.ctd.mail.MailService;
import it.lumontech.ctd.shipping.GridLayout.ColumnState;
import it.lumontech.ctd.shipping.ShipmentDtos.*;
import it.lumontech.ctd.shipping.ShipmentFields.BuiltIn;
import it.lumontech.ctd.tenant.TenantContext;
import jakarta.persistence.criteria.Predicate;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.time.Instant;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Griglia spedizioni stile foglio di calcolo: lettura paginata, modifica per cella, colonne personalizzate. */
@Service
public class ShipmentService {

    public static final String GRID = "shipments";

    /** Filtro della griglia. */
    public record Filter(String q, List<ShipmentStatus> statuses, UUID channelId, Instant updatedSince,
                         String sort, boolean desc, int page, int size) {}

    private final ShipmentRepository shipments;
    private final ShipmentEventRepository events;
    private final ShipmentColumnRepository columns;
    private final GridLayoutRepository layouts;
    private final ApplicationEventPublisher publisher;
    private final MailService mail;

    public ShipmentService(ShipmentRepository shipments, ShipmentEventRepository events, ShipmentColumnRepository columns,
                           GridLayoutRepository layouts, ApplicationEventPublisher publisher, MailService mail) {
        this.shipments = shipments;
        this.events = events;
        this.columns = columns;
        this.layouts = layouts;
        this.publisher = publisher;
        this.mail = mail;
    }

    // ---------- colonne ----------

    @Transactional(readOnly = true)
    public List<ColumnDef> columns() {
        Map<String, ColumnDef> defs = new LinkedHashMap<>();
        for (BuiltIn b : ShipmentFields.BUILT_IN) {
            defs.put(b.key(), new ColumnDef(b.key(), b.label(), b.type(), true, b.editable(), b.sortAttribute() != null,
                    b.options(), b.width(), false, null));
        }
        for (ShipmentColumn c : columns.findAllByOrderByCreatedAtAsc()) {
            defs.put(c.getKey(), new ColumnDef(c.getKey(), c.getLabel(), c.getType(), false, true, false,
                    c.getOptions(), 150, false, c.getId()));
        }
        List<ColumnDef> ordered = new ArrayList<>();
        layouts.findByGrid(GRID).ifPresent(l -> {
            for (ColumnState st : l.getColumns()) {
                ColumnDef d = defs.remove(st.key());
                if (d != null) {
                    ordered.add(new ColumnDef(d.key(), d.label(), d.type(), d.builtIn(), d.editable(), d.sortable(),
                            d.options(), st.width() == null ? d.width() : st.width(), st.hidden(), d.customId()));
                }
            }
        });
        ordered.addAll(defs.values());
        return ordered;
    }

    @Transactional
    public List<ColumnDef> saveLayout(List<ColumnState> states) {
        GridLayout layout = layouts.findByGrid(GRID).orElseGet(() -> layouts.save(new GridLayout(GRID)));
        layout.setColumns(states.stream()
                .map(s -> new ColumnState(s.key(), s.width() == null ? null : Math.max(50, Math.min(800, s.width())), s.hidden()))
                .toList());
        return columns();
    }

    @Transactional
    public ColumnDef addColumn(CustomColumnInput in) {
        String base = "cf_" + slug(in.label());
        String key = base;
        for (int i = 2; columns.existsByKey(key); i++) key = base + "_" + i;
        ShipmentColumn c = columns.save(new ShipmentColumn(key, in.label().trim(), in.type(), cleanOptions(in)));
        return new ColumnDef(c.getKey(), c.getLabel(), c.getType(), false, true, false, c.getOptions(), 150, false, c.getId());
    }

    @Transactional
    public void updateColumn(UUID id, CustomColumnInput in) {
        ShipmentColumn c = columns.findById(id).orElseThrow(() -> new NotFoundException("Colonna non trovata"));
        c.setLabel(in.label().trim());
        c.setType(in.type());
        c.setOptions(cleanOptions(in));
    }

    /** Elimina la colonna; i valori restano nel JSON delle righe ma non vengono più mostrati. */
    @Transactional
    public void deleteColumn(UUID id) {
        columns.delete(columns.findById(id).orElseThrow(() -> new NotFoundException("Colonna non trovata")));
    }

    // ---------- righe ----------

    @Transactional(readOnly = true)
    public PageResult page(Filter f) {
        int size = Math.max(1, Math.min(500, f.size()));
        Sort sort = ShipmentFields.builtIn(f.sort() == null ? "updatedAt" : f.sort())
                .map(BuiltIn::sortAttribute).filter(Objects::nonNull)
                .map(attr -> f.desc() ? Sort.by(attr).descending() : Sort.by(attr).ascending())
                .orElse(Sort.by("updatedAt").descending());
        Page<Shipment> page = shipments.findAll(spec(f), PageRequest.of(Math.max(0, f.page()), size, sort.and(Sort.by("id"))));
        List<ShipmentColumn> customs = columns.findAllByOrderByCreatedAtAsc();
        return new PageResult(page.getContent().stream().map(s -> ShipmentFields.row(s, customs)).toList(),
                page.getTotalElements(), page.getNumber(), size);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> get(UUID id) {
        return ShipmentFields.row(load(id), columns.findAllByOrderByCreatedAtAsc());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getByReference(String reference) {
        Shipment s = shipments.findByReference(reference).orElseThrow(() -> new NotFoundException("Spedizione non trovata"));
        return ShipmentFields.row(s, columns.findAllByOrderByCreatedAtAsc());
    }

    @Transactional
    public Map<String, Object> create(Map<String, Object> fields, String author, Channel channel) {
        Shipment s = newShipment(channel, author);
        applyAll(s, fields, author);
        shipments.save(s);
        events.save(new ShipmentEvent(s.getId(), s.getStatus(), null, "Spedizione creata", author));
        changed(s, false);
        return ShipmentFields.row(s, columns.findAllByOrderByCreatedAtAsc());
    }

    /** Modifica di una o più celle. */
    @Transactional
    public Map<String, Object> patch(UUID id, Map<String, Object> fields, String author) {
        Shipment s = load(id);
        applyAll(s, fields, author);
        changed(s, false);
        return ShipmentFields.row(s, columns.findAllByOrderByCreatedAtAsc());
    }

    @Transactional
    public int bulkPatch(List<UUID> ids, Map<String, Object> fields, String author) {
        if (ids.size() > 1000) throw new BusinessException("Massimo 1000 righe per volta");
        List<Shipment> list = shipments.findAllById(ids);
        list.forEach(s -> {
            applyAll(s, fields, author);
            changed(s, false);
        });
        return list.size();
    }

    @Transactional
    public Map<String, Object> changeStatus(UUID id, StatusInput in, String author) {
        Shipment s = load(id);
        ShipmentStatus previous = s.getStatus();
        s.setStatus(in.status());
        s.setUpdatedBy(author);
        onStatusChanged(s, previous, in.location(), in.note(), author);
        changed(s, false);
        return ShipmentFields.row(s, columns.findAllByOrderByCreatedAtAsc());
    }

    @Transactional
    public int delete(List<UUID> ids) {
        List<Shipment> list = shipments.findAllById(ids);
        list.forEach(s -> {
            events.deleteByShipmentId(s.getId());
            shipments.delete(s);
            changed(s, true);
        });
        return list.size();
    }

    @Transactional(readOnly = true)
    public List<EventView> history(UUID id) {
        load(id);
        return events.findByShipmentIdOrderByOccurredAtDesc(id).stream().map(EventView::of).toList();
    }

    @Transactional(readOnly = true)
    public Stats stats() {
        Map<ShipmentStatus, Long> by = new EnumMap<>(ShipmentStatus.class);
        for (Object[] r : shipments.countByStatusGrouped()) by.put((ShipmentStatus) r[0], (Long) r[1]);
        long total = by.values().stream().mapToLong(Long::longValue).sum();
        return new Stats(total, shipments.countByCreatedAtAfter(Instant.now().minus(7, ChronoUnit.DAYS)), by);
    }

    /**
     * Inserisce o aggiorna una spedizione proveniente da un canale/API, riconoscendola dall'ID esterno.
     * Senza ID esterno crea sempre una nuova riga.
     */
    @Transactional
    public UpsertResult upsertExternal(Channel channel, String externalId, Map<String, Object> fields, String author) {
        Optional<Shipment> existing = Optional.empty();
        if (externalId != null && !externalId.isBlank()) {
            existing = channel == null
                    ? shipments.findFirstByExternalIdAndChannelIsNull(externalId)
                    : shipments.findByChannelIdAndExternalId(channel.getId(), externalId);
        }
        Set<String> known = knownKeys();
        Map<String, Object> values = new LinkedHashMap<>();
        fields.forEach((k, v) -> {
            if (known.contains(k)) values.put(k, v);
        });
        if (externalId != null) values.put("externalId", externalId);
        if (existing.isPresent()) {
            Shipment s = existing.get();
            applyAll(s, values, author);
            changed(s, false);
            return new UpsertResult(s.getId(), s.getReference(), false);
        }
        Shipment s = newShipment(channel, author);
        applyAll(s, values, author);
        shipments.save(s);
        events.save(new ShipmentEvent(s.getId(), s.getStatus(), null,
                "Importata" + (channel == null ? " via API" : " dal canale " + channel.getName()), author));
        changed(s, false);
        return new UpsertResult(s.getId(), s.getReference(), true);
    }

    /** Chiavi dei campi scrivibili (fissi modificabili + colonne personalizzate). */
    @Transactional(readOnly = true)
    public Set<String> knownKeys() {
        Set<String> keys = new LinkedHashSet<>();
        ShipmentFields.BUILT_IN.stream().filter(BuiltIn::editable).forEach(b -> keys.add(b.key()));
        columns.findAllByOrderByCreatedAtAsc().forEach(c -> keys.add(c.getKey()));
        return keys;
    }

    // ---------- interni ----------

    private Shipment newShipment(Channel channel, String author) {
        String ref = "SP" + Year.now().getValue() + "-" + String.format("%06d", shipments.nextSequence());
        Shipment s = new Shipment(ref);
        s.setChannel(channel);
        s.setCreatedBy(author);
        s.setUpdatedBy(author);
        return s;
    }

    private void applyAll(Shipment s, Map<String, Object> fields, String author) {
        if (fields == null || fields.isEmpty()) return;
        Map<String, ShipmentColumn> customs = new HashMap<>();
        columns.findAllByOrderByCreatedAtAsc().forEach(c -> customs.put(c.getKey(), c));
        ShipmentStatus previous = s.getStatus();
        boolean isNew = s.getVersion() == 0 && s.getCreatedBy() != null && s.getUpdatedAt().equals(s.getCreatedAt());
        fields.forEach((k, v) -> {
            if (k.equals("id") || k.equals("version")) return;
            ShipmentFields.apply(s, k, v, customs);
        });
        s.setUpdatedBy(author);
        if (previous != s.getStatus() && !isNew) {
            onStatusChanged(s, previous, null, null, author);
        }
    }

    private void onStatusChanged(Shipment s, ShipmentStatus previous, String location, String note, String author) {
        if (previous == s.getStatus() && note == null) return;
        if (s.getStatus() == ShipmentStatus.DELIVERED && s.getDeliveredAt() == null) s.setDeliveredAt(Instant.now());
        events.save(new ShipmentEvent(s.getId(), s.getStatus(), location, note, author));
        if (s.isNotifyRecipient() && s.getEmail() != null && previous != s.getStatus()) {
            StringBuilder body = new StringBuilder("<p>Gentile ").append(MailService.escape(
                            s.getRecipientName() == null ? "cliente" : s.getRecipientName()))
                    .append(",</p><p>la spedizione <b>").append(s.getReference()).append("</b> è ora: <b>")
                    .append(label(s.getStatus())).append("</b>.</p>");
            if (s.getTrackingUrl() != null) {
                body.append("<p><a href=\"").append(MailService.escape(s.getTrackingUrl())).append("\">Segui la spedizione</a></p>");
            } else if (s.getTrackingNumber() != null) {
                body.append("<p>Tracking ").append(MailService.escape(s.getCarrier() == null ? "" : s.getCarrier()))
                        .append(": ").append(MailService.escape(s.getTrackingNumber())).append("</p>");
            }
            mail.send(s.getEmail(), "Spedizione " + s.getReference() + ": " + label(s.getStatus()), body.toString());
        }
    }

    public static String label(ShipmentStatus st) {
        return switch (st) {
            case DRAFT -> "Bozza";
            case READY -> "Pronta";
            case SHIPPED -> "Spedita";
            case IN_TRANSIT -> "In transito";
            case OUT_FOR_DELIVERY -> "In consegna";
            case DELIVERED -> "Consegnata";
            case EXCEPTION -> "Problema";
            case RETURNED -> "Resa";
            case CANCELLED -> "Annullata";
        };
    }

    private void changed(Shipment s, boolean deleted) {
        TenantContext.current().ifPresent(t -> publisher.publishEvent(new ShipmentChangedEvent(t, s.getId(), deleted)));
    }

    private Shipment load(UUID id) {
        return shipments.findById(id).orElseThrow(() -> new NotFoundException("Spedizione non trovata"));
    }

    private static Specification<Shipment> spec(Filter f) {
        return (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (f.q() != null && !f.q().isBlank()) {
                String like = "%" + f.q().trim().toLowerCase(Locale.ROOT).replace("%", "\\%").replace("_", "\\_") + "%";
                p.add(cb.or(
                        cb.like(cb.lower(root.get("reference")), like, '\\'),
                        cb.like(cb.lower(root.get("externalId")), like, '\\'),
                        cb.like(cb.lower(root.get("trackingNumber")), like, '\\'),
                        cb.like(cb.lower(root.get("recipientName")), like, '\\'),
                        cb.like(cb.lower(root.get("recipientCompany")), like, '\\'),
                        cb.like(cb.lower(root.get("city")), like, '\\'),
                        cb.like(cb.lower(root.get("email")), like, '\\'),
                        cb.like(cb.lower(root.get("carrier")), like, '\\')));
            }
            if (f.statuses() != null && !f.statuses().isEmpty()) p.add(root.get("status").in(f.statuses()));
            if (f.channelId() != null) p.add(cb.equal(root.get("channel").get("id"), f.channelId()));
            if (f.updatedSince() != null) p.add(cb.greaterThanOrEqualTo(root.get("updatedAt"), f.updatedSince()));
            return cb.and(p.toArray(Predicate[]::new));
        };
    }

    private static List<String> cleanOptions(CustomColumnInput in) {
        if (in.type() != ColumnType.SELECT || in.options() == null) return List.of();
        return in.options().stream().map(String::trim).filter(s -> !s.isEmpty()).distinct().limit(100).toList();
    }

    static String slug(String label) {
        String s = Normalizer.normalize(label, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
        if (s.isEmpty()) s = "campo";
        return s.length() > 40 ? s.substring(0, 40) : s;
    }
}
