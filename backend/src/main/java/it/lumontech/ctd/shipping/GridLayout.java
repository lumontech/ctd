package it.lumontech.ctd.shipping;

import it.lumontech.ctd.tenant.TenantScoped;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Ordine, larghezza e visibilità delle colonne della griglia, condivisi da tutto il tenant. */
@Entity
@Table(name = "grid_layout")
public class GridLayout extends TenantScoped {

    public record ColumnState(String key, Integer width, boolean hidden) {}

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "grid", nullable = false, length = 50)
    private String grid;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private List<ColumnState> columns = new ArrayList<>();

    protected GridLayout() {}

    public GridLayout(String grid) {
        this.grid = grid;
    }

    public UUID getId() { return id; }
    public String getGrid() { return grid; }
    public List<ColumnState> getColumns() { return columns; }
    public void setColumns(List<ColumnState> columns) { this.columns = new ArrayList<>(columns); }
}
