package it.lumontech.ctd.calendar;

import it.lumontech.ctd.tenant.TenantScoped;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "event_attendee")
public class EventAttendee extends TenantScoped {

    @Id
    private UUID id = UUID.randomUUID();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id")
    private CalendarEvent event;

    @Column(nullable = false, length = 254)
    private String email;

    @Column(length = 200)
    private String name;

    @Column(name = "user_id")
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AttendeeStatus status = AttendeeStatus.NEEDS_ACTION;

    /** Token segreto per rispondere all'invito via link email senza login. */
    @Column(name = "rsvp_token", nullable = false, unique = true, length = 64)
    private String rsvpToken;

    @Column(name = "responded_at")
    private Instant respondedAt;

    protected EventAttendee() {}

    public EventAttendee(CalendarEvent event, String email, String name, UUID userId, String rsvpToken) {
        this.event = event;
        this.email = email.trim().toLowerCase();
        this.name = name;
        this.userId = userId;
        this.rsvpToken = rsvpToken;
    }

    public UUID getId() { return id; }
    public CalendarEvent getEvent() { return event; }
    public String getEmail() { return email; }
    public String getName() { return name; }
    public UUID getUserId() { return userId; }
    public AttendeeStatus getStatus() { return status; }
    public void setStatus(AttendeeStatus status) { this.status = status; this.respondedAt = Instant.now(); }
    public String getRsvpToken() { return rsvpToken; }
    public Instant getRespondedAt() { return respondedAt; }
}
