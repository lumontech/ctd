package it.lumontech.ctd.calendar;

import it.lumontech.ctd.calendar.CalendarDtos.*;
import it.lumontech.ctd.calendar.CalendarService.Actor;
import it.lumontech.ctd.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/calendar/events")
@PreAuthorize("hasRole('VIEWER')")
public class CalendarController {

    private final CalendarService service;

    public CalendarController(CalendarService service) {
        this.service = service;
    }

    static Actor actor() {
        CurrentUser u = CurrentUser.get();
        return new Actor(u.userId(), u.fullName(), u.email(), u.role());
    }

    @GetMapping
    public List<EventView> list(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return service.list(actor(), from, to);
    }

    @GetMapping("/{id}")
    public EventView get(@PathVariable UUID id) {
        return service.get(actor(), id);
    }

    @PostMapping
    @PreAuthorize("hasRole('MEMBER')")
    @ResponseStatus(HttpStatus.CREATED)
    public EventView create(@Valid @RequestBody EventInput in) {
        return service.create(actor(), in);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('MEMBER')")
    public EventView update(@PathVariable UUID id, @Valid @RequestBody EventInput in) {
        return service.update(actor(), id, in);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasRole('MEMBER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable UUID id) {
        service.cancel(actor(), id);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('MEMBER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(actor(), id);
    }

    @PostMapping("/{id}/rsvp")
    public EventView rsvp(@PathVariable UUID id, @Valid @RequestBody RsvpInput in) {
        return service.respond(actor(), id, in.status());
    }

    @GetMapping(value = "/export.ics", produces = "text/calendar")
    public ResponseEntity<String> export(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
                                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"calendario.ics\"")
                .contentType(MediaType.parseMediaType("text/calendar; charset=UTF-8"))
                .body(service.exportIcs(actor(), from, to));
    }
}
