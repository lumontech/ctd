package it.lumontech.ctd.calendar;

import it.lumontech.ctd.mail.MailService;
import it.lumontech.ctd.tenant.TenantContext;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Link "Accetto / Forse / Rifiuto" presenti nelle email di invito: non richiede login. */
@RestController
@RequestMapping("/api/public/rsvp")
public class RsvpController {

    private final CalendarService service;

    public RsvpController(CalendarService service) {
        this.service = service;
    }

    @GetMapping(value = "/{token}", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> respond(@PathVariable String token, @RequestParam AttendeeStatus status) {
        if (!token.matches("[0-9a-f]{48}") || status == AttendeeStatus.NEEDS_ACTION) {
            return ResponseEntity.badRequest().body(page("Link non valido."));
        }
        return TenantContext.callAs(TenantContext.ROOT, () -> service.respondByToken(token, status))
                .map(title -> ResponseEntity.ok(page("Risposta registrata per <b>" + MailService.escape(title) + "</b>. Grazie!")))
                .orElseGet(() -> ResponseEntity.status(404).body(page("Invito non trovato o scaduto.")));
    }

    private static String page(String message) {
        return "<!doctype html><html lang=\"it\"><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width\">"
                + "<title>Invito</title><body style=\"font-family:system-ui;max-width:32rem;margin:4rem auto;padding:0 1rem\">"
                + "<p>" + message + "</p></body></html>";
    }
}
