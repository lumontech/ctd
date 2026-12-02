package it.lumontech.ctd.knowledge;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class KnowledgeDtos {
    private KnowledgeDtos() {}

    public record NoteInput(@NotBlank @Size(max = 200) String title, @NotBlank String content,
                            List<String> tags, List<String> sources) {}

    public record NoteSummary(UUID id, String title, List<String> tags, String excerpt, Instant updatedAt) {}

    public record NoteView(UUID id, String title, String content, List<String> tags, List<String> sources,
                           List<LinkRef> links, List<LinkRef> backlinks, String createdBy, Instant createdAt, Instant updatedAt) {}

    public record LinkRef(UUID id, String title) {}

    /** {@code id} null = collegamento a una nota non ancora scritta. */
    public record GraphNode(String key, UUID id, String title, List<String> tags, int degree, boolean missing) {}

    public record GraphLink(String source, String target) {}

    public record Graph(List<GraphNode> nodes, List<GraphLink> links) {}

    public record AskInput(@NotBlank @Size(max = 2000) String question) {}

    public record Answer(String answer, List<LinkRef> sources, String mode) {}

    public record SeedResult(int created, int skipped) {}
}
