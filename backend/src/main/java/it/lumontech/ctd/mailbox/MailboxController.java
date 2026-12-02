package it.lumontech.ctd.mailbox;

import it.lumontech.ctd.mailbox.MailboxDtos.*;
import it.lumontech.ctd.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** Posta personale dell'utente: configurazione casella (primo accesso), lettura e invio. */
@RestController
@RequestMapping("/api/mailbox")
@PreAuthorize("hasRole('VIEWER')")
public class MailboxController {

    private final MailboxService service;

    public MailboxController(MailboxService service) {
        this.service = service;
    }

    private static java.util.UUID me() {
        return CurrentUser.get().userId();
    }

    @GetMapping
    public MailboxView get() {
        return service.get(me());
    }

    @GetMapping("/providers")
    public List<ProviderView> providers() {
        return service.providers();
    }

    @PutMapping
    public MailboxView save(@Valid @RequestBody MailboxInput in) {
        return service.save(me(), in);
    }

    @PostMapping("/test")
    public TestResult test() {
        return service.test(me());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete() {
        service.delete(me());
    }

    @GetMapping("/folders")
    public List<FolderView> folders() {
        return service.folders(service.settingsFor(me()));
    }

    @GetMapping("/messages")
    public MessagePage messages(@RequestParam(defaultValue = "INBOX") String folder,
                                @RequestParam(defaultValue = "0") int page,
                                @RequestParam(defaultValue = "30") int size,
                                @RequestParam(required = false) String q) {
        return service.list(service.settingsFor(me()), folder, page, size, q);
    }

    @GetMapping("/messages/{uid}")
    public MessageDetail read(@PathVariable long uid, @RequestParam(defaultValue = "INBOX") String folder) {
        return service.read(service.settingsFor(me()), folder, uid);
    }

    @GetMapping("/messages/{uid}/attachments/{index}")
    public ResponseEntity<byte[]> attachment(@PathVariable long uid, @PathVariable int index,
                                             @RequestParam(defaultValue = "INBOX") String folder) {
        MailboxClient.AttachmentData a = service.attachment(service.settingsFor(me()), folder, uid, index);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(a.filename(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(a.data());
    }

    @PatchMapping("/messages/{uid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void flags(@PathVariable long uid, @RequestParam(defaultValue = "INBOX") String folder, @RequestBody FlagInput in) {
        service.flags(service.settingsFor(me()), folder, uid, in);
    }

    @DeleteMapping("/messages/{uid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long uid, @RequestParam(defaultValue = "INBOX") String folder) {
        service.delete(service.settingsFor(me()), folder, uid);
    }

    /** Invio: parte "message" in JSON + eventuali file "files". */
    @PostMapping(value = "/send", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void send(@Valid @RequestPart("message") SendInput in,
                     @RequestPart(value = "files", required = false) List<MultipartFile> files) {
        service.send(service.settingsFor(me()), service.signatureFor(me()), in, files);
    }
}
