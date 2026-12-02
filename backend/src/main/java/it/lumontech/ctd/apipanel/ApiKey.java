package it.lumontech.ctd.apipanel;

import it.lumontech.ctd.channel.Channel;
import it.lumontech.ctd.tenant.TenantScoped;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Chiave per le API pubbliche. Si salva solo l'hash SHA-256: la chiave in chiaro è mostrata una sola volta. */
@Entity
@Table(name = "api_key")
public class ApiKey extends TenantScoped {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, unique = true, length = 16)
    private String prefix;

    @Column(name = "key_hash", nullable = false, length = 64)
    private String keyHash;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private List<String> scopes = new ArrayList<>();

    /** Se valorizzato, le spedizioni create con questa chiave appartengono al canale (e ne usano la mappatura). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "channel_id")
    private Channel channel;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    @Column(name = "created_by", length = 200)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected ApiKey() {}

    public ApiKey(String name, String prefix, String keyHash, List<String> scopes, Channel channel, Instant expiresAt, String createdBy) {
        this.name = name;
        this.prefix = prefix;
        this.keyHash = keyHash;
        this.scopes = new ArrayList<>(scopes);
        this.channel = channel;
        this.expiresAt = expiresAt;
        this.createdBy = createdBy;
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getPrefix() { return prefix; }
    public String getKeyHash() { return keyHash; }
    public List<String> getScopes() { return scopes; }
    public void setScopes(List<String> scopes) { this.scopes = new ArrayList<>(scopes); }
    public Channel getChannel() { return channel; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getLastUsedAt() { return lastUsedAt; }
    public void setLastUsedAt(Instant lastUsedAt) { this.lastUsedAt = lastUsedAt; }
    public String getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }

    public boolean isUsable(Instant now) {
        return active && (expiresAt == null || expiresAt.isAfter(now));
    }
}
