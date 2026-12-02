package it.lumontech.ctd.channel;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ChannelDtos {
    private ChannelDtos() {}

    /** {@code secret}: null = invariato, stringa vuota = rimuovi, altrimenti nuovo valore. */
    public record ChannelInput(@NotBlank @Size(max = 150) String name, @NotNull ChannelKind kind, String description,
                               Boolean active, ChannelConfig config, String secret, Map<String, String> fieldMapping,
                               @Min(1) @Max(1440) Integer pollMinutes) {}

    public record ChannelView(UUID id, String name, ChannelKind kind, String description, boolean active,
                              ChannelConfig config, boolean hasSecret, Map<String, String> fieldMapping,
                              Integer pollMinutes, Instant lastSyncAt, String lastStatus, String lastMessage,
                              Instant createdAt) {
        static ChannelView of(Channel c) {
            return new ChannelView(c.getId(), c.getName(), c.getKind(), c.getDescription(), c.isActive(), c.getConfig(),
                    c.getSecretEncrypted() != null, c.getFieldMapping(), c.getPollMinutes(), c.getLastSyncAt(),
                    c.getLastStatus(), c.getLastMessage(), c.getCreatedAt());
        }
    }

    public record TestResult(boolean ok, String message, int itemsFound, List<Map<String, Object>> preview, String rawSample) {}

    public record SyncResult(boolean ok, int created, int updated, int failed, String message) {}

    public record SyncLogView(UUID id, Instant startedAt, Instant finishedAt, boolean ok, int created, int updated,
                              int failed, String message) {
        static SyncLogView of(ChannelSyncLog l) {
            return new SyncLogView(l.getId(), l.getStartedAt(), l.getFinishedAt(), l.isOk(), l.getCreated(),
                    l.getUpdated(), l.getFailed(), l.getMessage());
        }
    }

    /** Payload di prova per la mappatura: si incolla un JSON di esempio e si vede il risultato. */
    public record MappingPreviewInput(@NotNull Map<String, String> fieldMapping, String externalIdPath, @NotBlank String sampleJson) {}
}
