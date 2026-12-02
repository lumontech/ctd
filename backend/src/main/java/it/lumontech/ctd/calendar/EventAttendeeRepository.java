package it.lumontech.ctd.calendar;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface EventAttendeeRepository extends JpaRepository<EventAttendee, UUID> {
    @EntityGraph(attributePaths = "event")
    Optional<EventAttendee> findByRsvpToken(String token);
}
