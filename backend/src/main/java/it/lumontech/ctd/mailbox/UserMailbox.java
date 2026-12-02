package it.lumontech.ctd.mailbox;

import it.lumontech.ctd.channel.Channel;
import it.lumontech.ctd.tenant.TenantScoped;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Casella email personale di un utente nel tenant. Il server si prende dal provider scelto
 * (canale EMAIL_PROVIDER, es. Aruba) oppure dai campi personalizzati.
 */
@Entity
@Table(name = "user_mailbox")
public class UserMailbox extends TenantScoped {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "provider_channel_id")
    private Channel provider;

    @Column(name = "email_address", nullable = false, length = 254)
    private String emailAddress;

    @Column(name = "display_name", length = 200)
    private String displayName;

    @Column(nullable = false, length = 254)
    private String username;

    @Column(name = "password_enc", nullable = false, columnDefinition = "text")
    private String passwordEncrypted;

    @Column(name = "imap_host", length = 200) private String imapHost;
    @Column(name = "imap_port") private Integer imapPort;
    @Column(name = "imap_security", length = 10) private String imapSecurity;
    @Column(name = "smtp_host", length = 200) private String smtpHost;
    @Column(name = "smtp_port") private Integer smtpPort;
    @Column(name = "smtp_security", length = 10) private String smtpSecurity;

    @Column(columnDefinition = "text")
    private String signature;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "last_error", columnDefinition = "text")
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected UserMailbox() {}

    public UserMailbox(UUID userId) {
        this.userId = userId;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public Channel getProvider() { return provider; }
    public void setProvider(Channel provider) { this.provider = provider; }
    public String getEmailAddress() { return emailAddress; }
    public void setEmailAddress(String emailAddress) { this.emailAddress = emailAddress; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getPasswordEncrypted() { return passwordEncrypted; }
    public void setPasswordEncrypted(String passwordEncrypted) { this.passwordEncrypted = passwordEncrypted; }
    public String getImapHost() { return imapHost; }
    public void setImapHost(String imapHost) { this.imapHost = imapHost; }
    public Integer getImapPort() { return imapPort; }
    public void setImapPort(Integer imapPort) { this.imapPort = imapPort; }
    public String getImapSecurity() { return imapSecurity; }
    public void setImapSecurity(String imapSecurity) { this.imapSecurity = imapSecurity; }
    public String getSmtpHost() { return smtpHost; }
    public void setSmtpHost(String smtpHost) { this.smtpHost = smtpHost; }
    public Integer getSmtpPort() { return smtpPort; }
    public void setSmtpPort(Integer smtpPort) { this.smtpPort = smtpPort; }
    public String getSmtpSecurity() { return smtpSecurity; }
    public void setSmtpSecurity(String smtpSecurity) { this.smtpSecurity = smtpSecurity; }
    public String getSignature() { return signature; }
    public void setSignature(String signature) { this.signature = signature; }
    public Instant getVerifiedAt() { return verifiedAt; }
    public void setVerifiedAt(Instant verifiedAt) { this.verifiedAt = verifiedAt; }
    public String getLastError() { return lastError; }
    public void setLastError(String lastError) { this.lastError = lastError; }
    public Instant getCreatedAt() { return createdAt; }
}
