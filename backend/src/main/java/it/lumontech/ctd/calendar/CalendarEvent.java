package it.lumontech.ctd.calendar;

import it.lumontech.ctd.tenant.TenantScoped;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "calendar_event")
public class CalendarEvent extends TenantScoped {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(nullable = false, length = 300)
    private String title;

    @Column(columnDefinition = "text")
    private String description;

    @Column(length = 300)
    private String location;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;

    @Column(name = "end_at", nullable = false)
    private Instant endAt;

    @Column(name = "all_day", nullable = false)
    private boolean allDay;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EventVisibility visibility = EventVisibility.SHARED;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private EventAudience audience = EventAudience.ALL;

    @Column(length = 20)
    private String color;

    @Column(name = "organizer_id")
    private UUID organizerId;

    @Column(name = "organizer_name", nullable = false, length = 200)
    private String organizerName;

    @Column(name = "organizer_email", nullable = false, length = 254)
    private String organizerEmail;

    @Column(name = "reminder_minutes")
    private Integer reminderMinutes;

    @Column(name = "reminder_sent_at")
    private Instant reminderSentAt;

    @Column(nullable = false)
    private boolean cancelled;

    /** Numero di revisione iCalendar (SEQUENCE), incrementato a ogni modifica notificata. */
    @Column(nullable = false)
    private int sequence;

    @OneToMany(mappedBy = "event", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("email")
    private List<EventAttendee> attendees = new ArrayList<>();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public Instant getStartAt() { return startAt; }
    public void setStartAt(Instant startAt) { this.startAt = startAt; }
    public Instant getEndAt() { return endAt; }
    public void setEndAt(Instant endAt) { this.endAt = endAt; }
    public boolean isAllDay() { return allDay; }
    public void setAllDay(boolean allDay) { this.allDay = allDay; }
    public EventVisibility getVisibility() { return visibility; }
    public void setVisibility(EventVisibility visibility) { this.visibility = visibility; }
    public EventAudience getAudience() { return audience; }
    public void setAudience(EventAudience audience) { this.audience = audience; }
    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }
    public UUID getOrganizerId() { return organizerId; }
    public void setOrganizerId(UUID organizerId) { this.organizerId = organizerId; }
    public String getOrganizerName() { return organizerName; }
    public void setOrganizerName(String organizerName) { this.organizerName = organizerName; }
    public String getOrganizerEmail() { return organizerEmail; }
    public void setOrganizerEmail(String organizerEmail) { this.organizerEmail = organizerEmail; }
    public Integer getReminderMinutes() { return reminderMinutes; }
    public void setReminderMinutes(Integer reminderMinutes) { this.reminderMinutes = reminderMinutes; }
    public Instant getReminderSentAt() { return reminderSentAt; }
    public void setReminderSentAt(Instant reminderSentAt) { this.reminderSentAt = reminderSentAt; }
    public boolean isCancelled() { return cancelled; }
    public void setCancelled(boolean cancelled) { this.cancelled = cancelled; }
    public int getSequence() { return sequence; }
    public void bumpSequence() { this.sequence++; }
    public List<EventAttendee> getAttendees() { return attendees; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
