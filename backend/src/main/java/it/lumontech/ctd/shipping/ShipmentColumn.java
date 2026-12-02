package it.lumontech.ctd.shipping;

import it.lumontech.ctd.tenant.TenantScoped;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Colonna personalizzata della griglia spedizioni, definita dal tenant. */
@Entity
@Table(name = "shipment_column")
public class ShipmentColumn extends TenantScoped {

    @Id
    private UUID id = UUID.randomUUID();

    /** Chiave usata nelle righe e nelle API, sempre con prefisso {@code cf_}. */
    @Column(name = "col_key", nullable = false, length = 60, updatable = false)
    private String key;

    @Column(nullable = false, length = 100)
    private String label;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ColumnType type;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private List<String> options = new ArrayList<>();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected ShipmentColumn() {}

    public ShipmentColumn(String key, String label, ColumnType type, List<String> options) {
        this.key = key;
        this.label = label;
        this.type = type;
        setOptions(options);
    }

    public UUID getId() { return id; }
    public String getKey() { return key; }
    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }
    public ColumnType getType() { return type; }
    public void setType(ColumnType type) { this.type = type; }
    public List<String> getOptions() { return options; }
    public void setOptions(List<String> options) { this.options = options == null ? new ArrayList<>() : new ArrayList<>(options); }
}
