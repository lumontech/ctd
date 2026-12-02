package it.lumontech.ctd.calendar;

import it.lumontech.ctd.calendar.CalendarDtos.AttendeeInput;
import it.lumontech.ctd.calendar.CalendarDtos.EventInput;
import it.lumontech.ctd.calendar.CalendarDtos.EventView;
import it.lumontech.ctd.common.AppProperties;
import it.lumontech.ctd.mail.MailService;
import it.lumontech.ctd.tenant.Tenant;
import it.lumontech.ctd.tenant.TenantContext;
import it.lumontech.ctd.user.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CalendarAudienceTest {

    private final UUID tenantId = UUID.randomUUID();
    private final AppUser org = new AppUser("org@ctd.it", "Organizzatore", "x");
    private final AppUser anna = new AppUser("anna@ctd.it", "Anna", "x");
    private final AppUser bruno = new AppUser("bruno@ctd.it", "Bruno", "x");
    private CalendarService service;
    private final CalendarService.Actor actor = new CalendarService.Actor(org.getId(), "Organizzatore", "org@ctd.it", TenantRole.MEMBER);

    @BeforeEach
    void setUp() {
        TenantContext.set(tenantId);
        Tenant t = new Tenant("ctd", "CTD");
        MembershipRepository memberships = mock(MembershipRepository.class);
        when(memberships.findByTenantIdOrderByUserFullNameAsc(tenantId)).thenReturn(List.of(
                new Membership(org, t, TenantRole.MEMBER), new Membership(anna, t, TenantRole.MEMBER), new Membership(bruno, t, TenantRole.MEMBER)));
        AppUserRepository users = mock(AppUserRepository.class);
        when(users.findByEmailIgnoreCase(any())).thenReturn(Optional.empty());
        CalendarEventRepository events = mock(CalendarEventRepository.class);
        when(events.save(any())).thenAnswer(i -> i.getArgument(0));
        service = new CalendarService(events, mock(EventAttendeeRepository.class), users, memberships,
                mock(MailService.class), mock(AppProperties.class));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private EventInput input(EventAudience audience, List<UUID> members, List<AttendeeInput> external) {
        Instant s = Instant.parse("2027-01-10T09:00:00Z");
        return new EventInput("Riunione", null, null, s, s.plusSeconds(3600), false, null, null, null,
                external, false, audience, members);
    }

    @Test
    void tuttiInvitaOgniMembroTranneOrganizzatore() {
        EventView v = service.create(actor, input(EventAudience.ALL, null, List.of(new AttendeeInput("cliente@x.it", null))));
        assertThat(v.audience()).isEqualTo(EventAudience.ALL);
        assertThat(v.attendees()).extracting(a -> a.email()).containsExactlyInAnyOrder("anna@ctd.it", "bruno@ctd.it", "cliente@x.it");
    }

    @Test
    void personeSelezionateInvitaSoloLeScelte() {
        EventView v = service.create(actor, input(EventAudience.PEOPLE, List.of(anna.getId()), null));
        assertThat(v.audience()).isEqualTo(EventAudience.PEOPLE);
        assertThat(v.visibility()).isEqualTo(EventVisibility.PRIVATE);
        assertThat(v.attendees()).extracting(a -> a.email()).containsExactly("anna@ctd.it");
    }

    @Test
    void senzaAudienceIlDefaultETutti() {
        EventView v = service.create(actor, input(null, null, null));
        assertThat(v.audience()).isEqualTo(EventAudience.ALL);
        assertThat(v.attendees()).hasSize(2);
    }
}
