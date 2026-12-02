package it.lumontech.ctd.channel;

import it.lumontech.ctd.tenant.TenantScoped;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "channel_sync_log")
public class ChannelSyncLog extends TenantScoped {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "channel_id", nullable = false)
    private UUID channelId;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "finished_at", nullable = false)
    private Instant finishedAt = Instant.now();

    @Column(nullable = false)
    private boolean ok;

    @Column(nullable = false)
    private int created;

    @Column(nullable = false)
    private int updated;

    @Column(nullable = false)
    private int failed;

    @Column(columnDefinition = "text")
    private String message;

    protected ChannelSyncLog() {}

    public ChannelSyncLog(UUID channelId, Instant startedAt, boolean ok, int created, int updated, int failed, String message) {
        this.channelId = channelId;
        this.startedAt = startedAt;
        this.ok = ok;
        this.created = created;
        this.updated = updated;
        this.failed = failed;
        this.message = message;
    }

    public UUID getId() { return id; }
    public UUID getChannelId() { return channelId; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getFinishedAt() { return finishedAt; }
    public boolean isOk() { return ok; }
    public int getCreated() { return created; }
    public int getUpdated() { return updated; }
    public int getFailed() { return failed; }
    public String getMessage() { return message; }
}
