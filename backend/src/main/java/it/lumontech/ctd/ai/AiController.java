package it.lumontech.ctd.ai;

import it.lumontech.ctd.security.CurrentUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/ai")
@PreAuthorize("hasRole('VIEWER')")
public class AiController {

    private final AiService ai;
    private final AiIndexer indexer;

    public AiController(AiService ai, AiIndexer indexer) {
        this.ai = ai;
        this.indexer = indexer;
    }

    @GetMapping("/status")
    public Map<String, Boolean> status() {
        return Map.of("vectorSearch", ai.vectorAvailable(), "chat", ai.chatAvailable());
    }

    /** Ricerca semantica su spedizioni e note ({@code type}: shipment, note o vuoto per entrambi). */
    @GetMapping("/search")
    public List<AiService.Hit> search(@RequestParam String q, @RequestParam(required = false) String type,
                                      @RequestParam(defaultValue = "10") int topK) {
        return ai.search(q, type, Math.min(topK, 50));
    }

    @PostMapping("/reindex")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Integer> reindex() {
        return Map.of("indexed", indexer.reindexAll(CurrentUser.get().tenantId()));
    }
}
