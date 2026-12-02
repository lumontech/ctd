package it.lumontech.ctd.channel;

import it.lumontech.ctd.tenant.TenantScoped;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "channel")
public class Channel extends TenantScoped {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ChannelKind kind;

    @Column(columnDefinition = "text")
    private String description;

    @Column(nullable = false)
    private boolean active = true;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private ChannelConfig config = new ChannelConfig();

    /** Token/password dell'API esterna, cifrata con {@link it.lumontech.ctd.common.CredentialCipher}. */
    @Column(name = "secret_enc", columnDefinition = "text")
    private String secretEncrypted;

    /** Mappatura campo spedizione → JSON Pointer nel dato ricevuto (es. recipientName → /customer/name). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "field_mapping", nullable = false, columnDefinition = "jsonb")
    private Map<String, String> fieldMapping = new LinkedHashMap<>();

    @Column(name = "poll_minutes")
    private Integer pollMinutes;

    @Column(name = "last_sync_at")
    private Instant lastSyncAt;

    @Column(name = "last_status", length = 20)
    private String lastStatus;

    @Column(name = "last_message", columnDefinition = "text")
    private String lastMessage;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected Channel() {}

    public Channel(String name, ChannelKind kind) {
        this.name = name;
        this.kind = kind;
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public ChannelKind getKind() { return kind; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public ChannelConfig getConfig() { return config; }
    public void setConfig(ChannelConfig config) { this.config = config == null ? new ChannelConfig() : config; }
    public String getSecretEncrypted() { return secretEncrypted; }
    public void setSecretEncrypted(String secretEncrypted) { this.secretEncrypted = secretEncrypted; }
    public Map<String, String> getFieldMapping() { return fieldMapping; }
    public void setFieldMapping(Map<String, String> m) { this.fieldMapping = m == null ? new LinkedHashMap<>() : new LinkedHashMap<>(m); }
    public Integer getPollMinutes() { return pollMinutes; }
    public void setPollMinutes(Integer pollMinutes) { this.pollMinutes = pollMinutes; }
    public Instant getLastSyncAt() { return lastSyncAt; }
    public String getLastStatus() { return lastStatus; }
    public String getLastMessage() { return lastMessage; }
    public Instant getCreatedAt() { return createdAt; }

    public void recordSync(String status, String message) {
        this.lastSyncAt = Instant.now();
        this.lastStatus = status;
        this.lastMessage = message;
    }
}
