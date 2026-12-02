package it.lumontech.ctd.calendar;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class CalendarDtos {
    private CalendarDtos() {}

    public record AttendeeInput(@NotBlank @Email String email, @Size(max = 200) String name) {}

    public record EventInput(
            @NotBlank @Size(max = 300) String title,
            String description,
            @Size(max = 300) String location,
            @NotNull Instant startAt,
            @NotNull Instant endAt,
            boolean allDay,
            EventVisibility visibility,
            @Size(max = 20) String color,
            @Min(0) @Max(10080) Integer reminderMinutes,
            List<@Valid AttendeeInput> attendees,
            Boolean notifyAttendees,
            /** Tutti i membri (default) oppure solo le persone scelte. */
            EventAudience audience,
            /** Utenti del tenant da invitare quando audience = PEOPLE. */
            @Size(max = 500) List<UUID> memberIds) {}

    public record AttendeeView(UUID id, String email, String name, UUID userId, AttendeeStatus status, Instant respondedAt) {
        static AttendeeView of(EventAttendee a) {
            return new AttendeeView(a.getId(), a.getEmail(), a.getName(), a.getUserId(), a.getStatus(), a.getRespondedAt());
        }
    }

    public record EventView(UUID id, String title, String description, String location, Instant startAt, Instant endAt,
                            boolean allDay, EventVisibility visibility, EventAudience audience, String color, UUID organizerId,
                            String organizerName, String organizerEmail, Integer reminderMinutes, boolean cancelled,
                            boolean editable, AttendeeStatus myStatus, List<AttendeeView> attendees,
                            Instant createdAt, Instant updatedAt) {}

    public record RsvpInput(@NotNull AttendeeStatus status) {}
}
