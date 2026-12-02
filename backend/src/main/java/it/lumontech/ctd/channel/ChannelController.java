package it.lumontech.ctd.channel;

import it.lumontech.ctd.channel.ChannelDtos.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** Pannello "Canali": riservato agli amministratori del tenant. */
@RestController
@RequestMapping("/api/channels")
@PreAuthorize("hasRole('ADMIN')")
public class ChannelController {

    private final ChannelService service;

    public ChannelController(ChannelService service) {
        this.service = service;
    }

    @GetMapping
    public List<ChannelView> list() {
        return service.list();
    }

    @GetMapping("/email-presets")
    public List<EmailPresets.Preset> presets() {
        return EmailPresets.ALL;
    }

    @GetMapping("/{id}")
    public ChannelView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ChannelView create(@Valid @RequestBody ChannelInput in) {
        return service.create(in);
    }

    @PutMapping("/{id}")
    public ChannelView update(@PathVariable UUID id, @Valid @RequestBody ChannelInput in) {
        return service.update(id, in);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    @PostMapping("/{id}/test")
    public TestResult test(@PathVariable UUID id) {
        return service.test(id);
    }

    @PostMapping("/{id}/sync")
    public SyncResult sync(@PathVariable UUID id) {
        return service.sync(id);
    }

    @GetMapping("/{id}/logs")
    public List<SyncLogView> logs(@PathVariable UUID id) {
        return service.logs(id);
    }

    @PostMapping("/mapping-preview")
    public TestResult preview(@Valid @RequestBody MappingPreviewInput in) {
        return service.previewMapping(in);
    }
}
