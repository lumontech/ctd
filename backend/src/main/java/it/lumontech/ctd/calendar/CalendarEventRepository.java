package it.lumontech.ctd.calendar;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface CalendarEventRepository extends JpaRepository<CalendarEvent, UUID> {

    @EntityGraph(attributePaths = "attendees")
    @Query("select e from CalendarEvent e where e.startAt < :to and e.endAt > :from order by e.startAt")
    List<CalendarEvent> findInRange(@Param("from") Instant from, @Param("to") Instant to);

    @Query("""
            select e from CalendarEvent e
            where e.cancelled = false and e.reminderMinutes is not null and e.reminderSentAt is null
              and e.startAt > :now and e.startAt < :horizon
            """)
    List<CalendarEvent> findPendingReminders(@Param("now") Instant now, @Param("horizon") Instant horizon);
}
