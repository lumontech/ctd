package it.lumontech.ctd.calendar;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Collection;

/** Generazione minimale di iCalendar (RFC 5545) per inviti e export. */
public final class IcsBuilder {

    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    private IcsBuilder() {}

    public static String invitation(CalendarEvent e, String method, String domain) {
        StringBuilder sb = header(method);
        vevent(sb, e, domain, method);
        return sb.append("END:VCALENDAR\r\n").toString();
    }

    public static String feed(Collection<CalendarEvent> events, String domain) {
        StringBuilder sb = header("PUBLISH");
        events.forEach(e -> vevent(sb, e, domain, "PUBLISH"));
        return sb.append("END:VCALENDAR\r\n").toString();
    }

    private static StringBuilder header(String method) {
        return new StringBuilder()
                .append("BEGIN:VCALENDAR\r\n")
                .append("PRODID:-//CTD//Calendario condiviso//IT\r\n")
                .append("VERSION:2.0\r\n")
                .append("CALSCALE:GREGORIAN\r\n")
                .append("METHOD:").append(method).append("\r\n");
    }

    private static void vevent(StringBuilder sb, CalendarEvent e, String domain, String method) {
        sb.append("BEGIN:VEVENT\r\n");
        line(sb, "UID", e.getId() + "@" + domain);
        line(sb, "DTSTAMP", UTC.format(Instant.now()));
        if (e.isAllDay()) {
            sb.append("DTSTART;VALUE=DATE:").append(DATE.format(e.getStartAt())).append("\r\n");
            sb.append("DTEND;VALUE=DATE:").append(DATE.format(e.getEndAt())).append("\r\n");
        } else {
            line(sb, "DTSTART", UTC.format(e.getStartAt()));
            line(sb, "DTEND", UTC.format(e.getEndAt()));
        }
        line(sb, "SEQUENCE", String.valueOf(e.getSequence()));
        line(sb, "SUMMARY", text(e.getTitle()));
        if (e.getDescription() != null) line(sb, "DESCRIPTION", text(e.getDescription()));
        if (e.getLocation() != null) line(sb, "LOCATION", text(e.getLocation()));
        sb.append(fold("ORGANIZER;CN=" + param(e.getOrganizerName()) + ":mailto:" + e.getOrganizerEmail())).append("\r\n");
        for (EventAttendee a : e.getAttendees()) {
            String cn = a.getName() == null ? a.getEmail() : a.getName();
            sb.append(fold("ATTENDEE;CN=" + param(cn) + ";ROLE=REQ-PARTICIPANT;PARTSTAT=" + partstat(a.getStatus())
                    + ";RSVP=TRUE:mailto:" + a.getEmail())).append("\r\n");
        }
        line(sb, "STATUS", e.isCancelled() || "CANCEL".equals(method) ? "CANCELLED" : "CONFIRMED");
        sb.append("END:VEVENT\r\n");
    }

    private static String partstat(AttendeeStatus s) {
        return switch (s) {
            case NEEDS_ACTION -> "NEEDS-ACTION";
            case ACCEPTED -> "ACCEPTED";
            case TENTATIVE -> "TENTATIVE";
            case DECLINED -> "DECLINED";
        };
    }

    private static void line(StringBuilder sb, String name, String value) {
        sb.append(fold(name + ":" + value)).append("\r\n");
    }

    static String text(String v) {
        return v.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r\n", "\\n").replace("\n", "\\n");
    }

    private static String param(String v) {
        return "\"" + v.replace("\"", "'") + "\"";
    }

    /** Le righe iCalendar non devono superare 75 ottetti: si spezzano con CRLF + spazio. */
    static String fold(String line) {
        if (line.length() <= 73) return line;
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < line.length()) {
            int end = Math.min(line.length(), i + (i == 0 ? 73 : 72));
            if (i > 0) out.append("\r\n ");
            out.append(line, i, end);
            i = end;
        }
        return out.toString();
    }
}
