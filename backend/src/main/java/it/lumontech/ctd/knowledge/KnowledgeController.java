package it.lumontech.ctd.knowledge;

import it.lumontech.ctd.knowledge.KnowledgeDtos.*;
import it.lumontech.ctd.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/knowledge")
@PreAuthorize("hasRole('VIEWER')")
public class KnowledgeController {

    private final KnowledgeService service;

    public KnowledgeController(KnowledgeService service) {
        this.service = service;
    }

    @GetMapping("/notes")
    public List<NoteSummary> list() {
        return service.list();
    }

    @GetMapping("/notes/{id}")
    public NoteView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping("/notes")
    @PreAuthorize("hasRole('MEMBER')")
    @ResponseStatus(HttpStatus.CREATED)
    public NoteView create(@Valid @RequestBody NoteInput in) {
        return service.create(in, CurrentUser.get().fullName());
    }

    @PutMapping("/notes/{id}")
    @PreAuthorize("hasRole('MEMBER')")
    public NoteView update(@PathVariable UUID id, @Valid @RequestBody NoteInput in) {
        return service.update(id, in);
    }

    @DeleteMapping("/notes/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    @GetMapping("/graph")
    public Graph graph() {
        return service.graph();
    }

    @PostMapping("/ask")
    public Answer ask(@Valid @RequestBody AskInput in) {
        return service.ask(in.question());
    }

    /** Importa le note iniziali su CTD Centro Tessile Denim (raccolte da fonti pubbliche). */
    @PostMapping("/seed")
    @PreAuthorize("hasRole('ADMIN')")
    public SeedResult seed() {
        return service.seed(CurrentUser.get().fullName());
    }
}
