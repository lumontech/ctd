package it.lumontech.ctd.shipping;

import it.lumontech.ctd.tenant.TenantScoped;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/** Storico dei cambi di stato di una spedizione. */
@Entity
@Table(name = "shipment_event")
public class ShipmentEvent extends TenantScoped {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "shipment_id", nullable = false)
    private UUID shipmentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ShipmentStatus status;

    @Column(length = 200)
    private String location;

    @Column(columnDefinition = "text")
    private String note;

    @Column(length = 200)
    private String author;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt = Instant.now();

    protected ShipmentEvent() {}

    public ShipmentEvent(UUID shipmentId, ShipmentStatus status, String location, String note, String author) {
        this.shipmentId = shipmentId;
        this.status = status;
        this.location = location;
        this.note = note;
        this.author = author;
    }

    public UUID getId() { return id; }
    public UUID getShipmentId() { return shipmentId; }
    public ShipmentStatus getStatus() { return status; }
    public String getLocation() { return location; }
    public String getNote() { return note; }
    public String getAuthor() { return author; }
    public Instant getOccurredAt() { return occurredAt; }
}
