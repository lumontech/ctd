package it.lumontech.ctd.calendar;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class IcsBuilderTest {

    @Test
    void escapesAndFoldsLongLines() {
        assertThat(IcsBuilder.text("a;b,c\nd")).isEqualTo("a\\;b\\,c\\nd");
        String folded = IcsBuilder.fold("DESCRIPTION:" + "x".repeat(200));
        for (String line : folded.split("\r\n")) assertThat(line.length()).isLessThanOrEqualTo(75);
    }

    @Test
    void invitationContainsCoreFields() {
        CalendarEvent e = new CalendarEvent();
        e.setTitle("Riunione");
        e.setStartAt(Instant.parse("2026-12-10T09:00:00Z"));
        e.setEndAt(Instant.parse("2026-12-10T10:00:00Z"));
        e.setOrganizerName("Mario");
        e.setOrganizerEmail("mario@example.com");
        e.getAttendees().add(new EventAttendee(e, "Ospite@Example.com", "Ospite", null, "t"));
        String ics = IcsBuilder.invitation(e, "REQUEST", "ctd.local");
        assertThat(ics).contains("METHOD:REQUEST", "DTSTART:20261210T090000Z", "SUMMARY:Riunione",
                "mailto:ospite@example.com", "STATUS:CONFIRMED");
        assertThat(IcsBuilder.invitation(e, "CANCEL", "ctd.local")).contains("STATUS:CANCELLED");
    }
}
