package it.lumontech.ctd.shipping;

import it.lumontech.ctd.channel.Channel;
import it.lumontech.ctd.tenant.TenantScoped;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Riga della griglia spedizioni: campi fissi + valori delle colonne personalizzate in {@link #custom}. */
@Entity
@Table(name = "shipment")
public class Shipment extends TenantScoped {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(nullable = false, length = 30, updatable = false)
    private String reference;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "channel_id")
    private Channel channel;

    @Column(name = "external_id", length = 200)
    private String externalId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ShipmentStatus status = ShipmentStatus.DRAFT;

    @Column(length = 100) private String carrier;
    @Column(name = "tracking_number", length = 100) private String trackingNumber;
    @Column(name = "tracking_url", length = 500) private String trackingUrl;
    @Column(name = "recipient_name", length = 200) private String recipientName;
    @Column(name = "recipient_company", length = 200) private String recipientCompany;
    @Column(length = 300) private String address;
    @Column(length = 120) private String city;
    @Column(length = 20) private String zip;
    @Column(length = 10) private String province;
    @Column(length = 2) private String country;
    @Column(length = 254) private String email;
    @Column(length = 50) private String phone;
    private Integer packages;
    @Column(name = "weight_kg", precision = 10, scale = 3) private BigDecimal weightKg;
    @Column(name = "cod_amount", precision = 12, scale = 2) private BigDecimal codAmount;
    @Column(name = "ship_date") private LocalDate shipDate;
    @Column(name = "delivered_at") private Instant deliveredAt;
    @Column(columnDefinition = "text") private String notes;
    @Column(name = "notify_recipient", nullable = false) private boolean notifyRecipient;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> custom = new LinkedHashMap<>();

    @Column(name = "created_by", length = 200) private String createdBy;
    @Column(name = "updated_by", length = 200) private String updatedBy;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();

    @Version
    private long version;

    protected Shipment() {}

    public Shipment(String reference) {
        this.reference = reference;
    }

    @PreUpdate
    void touch() { updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public String getReference() { return reference; }
    public Channel getChannel() { return channel; }
    public void setChannel(Channel channel) { this.channel = channel; }
    public String getExternalId() { return externalId; }
    public void setExternalId(String externalId) { this.externalId = externalId; }
    public ShipmentStatus getStatus() { return status; }
    public void setStatus(ShipmentStatus status) { this.status = status; }
    public String getCarrier() { return carrier; }
    public void setCarrier(String carrier) { this.carrier = carrier; }
    public String getTrackingNumber() { return trackingNumber; }
    public void setTrackingNumber(String trackingNumber) { this.trackingNumber = trackingNumber; }
    public String getTrackingUrl() { return trackingUrl; }
    public void setTrackingUrl(String trackingUrl) { this.trackingUrl = trackingUrl; }
    public String getRecipientName() { return recipientName; }
    public void setRecipientName(String recipientName) { this.recipientName = recipientName; }
    public String getRecipientCompany() { return recipientCompany; }
    public void setRecipientCompany(String recipientCompany) { this.recipientCompany = recipientCompany; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getZip() { return zip; }
    public void setZip(String zip) { this.zip = zip; }
    public String getProvince() { return province; }
    public void setProvince(String province) { this.province = province; }
    public String getCountry() { return country; }
    public void setCountry(String country) { this.country = country; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public Integer getPackages() { return packages; }
    public void setPackages(Integer packages) { this.packages = packages; }
    public BigDecimal getWeightKg() { return weightKg; }
    public void setWeightKg(BigDecimal weightKg) { this.weightKg = weightKg; }
    public BigDecimal getCodAmount() { return codAmount; }
    public void setCodAmount(BigDecimal codAmount) { this.codAmount = codAmount; }
    public LocalDate getShipDate() { return shipDate; }
    public void setShipDate(LocalDate shipDate) { this.shipDate = shipDate; }
    public Instant getDeliveredAt() { return deliveredAt; }
    public void setDeliveredAt(Instant deliveredAt) { this.deliveredAt = deliveredAt; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public boolean isNotifyRecipient() { return notifyRecipient; }
    public void setNotifyRecipient(boolean notifyRecipient) { this.notifyRecipient = notifyRecipient; }
    public Map<String, Object> getCustom() { return custom; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
    public String getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(String updatedBy) { this.updatedBy = updatedBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public long getVersion() { return version; }
}
