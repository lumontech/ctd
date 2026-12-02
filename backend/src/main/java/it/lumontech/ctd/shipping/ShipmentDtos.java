package it.lumontech.ctd.shipping;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ShipmentDtos {
    private ShipmentDtos() {}

    /** Colonna della griglia (fissa o personalizzata) con stato di layout. */
    public record ColumnDef(String key, String label, ColumnType type, boolean builtIn, boolean editable,
                            boolean sortable, List<String> options, int width, boolean hidden, UUID customId) {}

    public record PageResult(List<Map<String, Object>> rows, long total, int page, int size) {}

    public record CustomColumnInput(@NotBlank @Size(max = 100) String label, @NotNull ColumnType type, List<String> options) {}

    public record EventView(UUID id, ShipmentStatus status, String location, String note, String author, Instant occurredAt) {
        static EventView of(ShipmentEvent e) {
            return new EventView(e.getId(), e.getStatus(), e.getLocation(), e.getNote(), e.getAuthor(), e.getOccurredAt());
        }
    }

    public record StatusInput(@NotNull ShipmentStatus status, @Size(max = 200) String location, String note) {}

    public record BulkIds(@NotNull List<UUID> ids) {}

    public record BulkUpdate(@NotNull List<UUID> ids, @NotNull Map<String, Object> fields) {}

    public record Stats(long total, long last7Days, Map<ShipmentStatus, Long> byStatus) {}

    /** Esito di un upsert da API o canale. */
    public record UpsertResult(UUID id, String reference, boolean created) {}
}
