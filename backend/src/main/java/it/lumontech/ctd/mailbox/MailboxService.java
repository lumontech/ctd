package it.lumontech.ctd.mailbox;

import it.lumontech.ctd.channel.Channel;
import it.lumontech.ctd.channel.ChannelConfig;
import it.lumontech.ctd.channel.ChannelKind;
import it.lumontech.ctd.channel.ChannelService;
import it.lumontech.ctd.common.BusinessException;
import it.lumontech.ctd.common.CredentialCipher;
import it.lumontech.ctd.common.HostGuard;
import it.lumontech.ctd.common.NotFoundException;
import it.lumontech.ctd.mailbox.MailboxDtos.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Configurazione della casella personale e operazioni di posta dell'utente. */
@Service
public class MailboxService {

    private static final Set<String> SECURITY = Set.of("SSL", "STARTTLS", "NONE");

    private final UserMailboxRepository mailboxes;
    private final ChannelService channels;
    private final CredentialCipher cipher;
    private final HostGuard hostGuard;
    private final MailboxClient client;

    public MailboxService(UserMailboxRepository mailboxes, ChannelService channels, CredentialCipher cipher,
                          HostGuard hostGuard, MailboxClient client) {
        this.mailboxes = mailboxes;
        this.channels = channels;
        this.cipher = cipher;
        this.hostGuard = hostGuard;
        this.client = client;
    }

    @Transactional
    public List<ProviderView> providers() {
        return channels.emailProviders().stream().map(c -> {
            ChannelConfig cfg = c.getConfig();
            return new ProviderView(c.getId(), c.getName(), c.getDescription(), cfg.preset, cfg.imapHost, cfg.imapPort,
                    cfg.smtpHost, cfg.smtpPort);
        }).toList();
    }

    @Transactional(readOnly = true)
    public MailboxView get(UUID userId) {
        return mailboxes.findByUserId(userId).map(MailboxService::view).orElse(MailboxView.empty());
    }

    /** Salva la casella dopo aver verificato la connessione IMAP e SMTP. */
    @Transactional
    public MailboxView save(UUID userId, MailboxInput in) {
        UserMailbox mb = mailboxes.findByUserId(userId).orElseGet(() -> new UserMailbox(userId));
        if (in.providerId() != null) {
            Channel p = channels.find(in.providerId())
                    .filter(c -> c.getKind() == ChannelKind.EMAIL_PROVIDER && c.isActive())
                    .orElseThrow(() -> new BusinessException("Provider email non disponibile"));
            mb.setProvider(p);
            mb.setImapHost(null); mb.setImapPort(null); mb.setImapSecurity(null);
            mb.setSmtpHost(null); mb.setSmtpPort(null); mb.setSmtpSecurity(null);
        } else {
            if (in.imapHost() == null || in.smtpHost() == null || in.imapPort() == null || in.smtpPort() == null) {
                throw new BusinessException("Indica server e porte IMAP e SMTP oppure scegli un provider");
            }
            hostGuard.checkHost(in.imapHost());
            hostGuard.checkHost(in.smtpHost());
            mb.setProvider(null);
            mb.setImapHost(in.imapHost().trim());
            mb.setImapPort(in.imapPort());
            mb.setImapSecurity(security(in.imapSecurity()));
            mb.setSmtpHost(in.smtpHost().trim());
            mb.setSmtpPort(in.smtpPort());
            mb.setSmtpSecurity(security(in.smtpSecurity()));
        }
        String email = in.emailAddress().trim().toLowerCase();
        mb.setEmailAddress(email);
        mb.setDisplayName(blank(in.displayName()));
        mb.setUsername(blank(in.username()) == null ? email : in.username().trim());
        if (in.password() != null && !in.password().isEmpty()) {
            mb.setPasswordEncrypted(cipher.encrypt(in.password()));
        } else if (mb.getPasswordEncrypted() == null) {
            throw new BusinessException("Inserisci la password della casella");
        }
        mb.setSignature(in.signature());
        MailServerSettings s = settings(mb);
        client.testImap(s);
        client.testSmtp(s);
        mb.setVerifiedAt(Instant.now());
        mb.setLastError(null);
        return view(mailboxes.save(mb));
    }

    @Transactional
    public TestResult test(UUID userId) {
        UserMailbox mb = load(userId);
        MailServerSettings s = settings(mb);
        boolean imap = false, smtp = false;
        StringBuilder msg = new StringBuilder();
        try { client.testImap(s); imap = true; } catch (BusinessException e) { msg.append(e.getMessage()).append(". "); }
        try { client.testSmtp(s); smtp = true; } catch (BusinessException e) { msg.append(e.getMessage()).append(". "); }
        if (imap && smtp) {
            mb.setVerifiedAt(Instant.now());
            mb.setLastError(null);
            return new TestResult(true, true, "Connessione riuscita");
        }
        mb.setLastError(msg.toString().trim());
        return new TestResult(imap, smtp, msg.toString().trim());
    }

    @Transactional
    public void delete(UUID userId) {
        mailboxes.findByUserId(userId).ifPresent(mailboxes::delete);
    }

    /** Parametri di connessione: letti in transazione, poi usati fuori (le chiamate IMAP/SMTP sono lente). */
    @Transactional(readOnly = true)
    public MailServerSettings settingsFor(UUID userId) {
        return settings(load(userId));
    }

    @Transactional(readOnly = true)
    public String signatureFor(UUID userId) {
        return load(userId).getSignature();
    }

    public List<FolderView> folders(MailServerSettings s) {
        return client.folders(s);
    }

    public MessagePage list(MailServerSettings s, String folder, int page, int size, String q) {
        return client.list(s, folder, Math.max(0, page), Math.max(1, Math.min(size, 100)), q);
    }

    public MessageDetail read(MailServerSettings s, String folder, long uid) {
        return client.read(s, folder, uid);
    }

    public MailboxClient.AttachmentData attachment(MailServerSettings s, String folder, long uid, int index) {
        return client.attachment(s, folder, uid, index);
    }

    public void flags(MailServerSettings s, String folder, long uid, FlagInput in) {
        client.setFlags(s, folder, uid, in);
    }

    public void delete(MailServerSettings s, String folder, long uid) {
        client.delete(s, folder, uid);
    }

    public void send(MailServerSettings s, String signature, SendInput in, List<MultipartFile> files) {
        long totalSize = files == null ? 0 : files.stream().mapToLong(MultipartFile::getSize).sum();
        if (totalSize > 20L * 1024 * 1024) throw new BusinessException("Allegati oltre 20 MB");
        String inReplyTo = null;
        if (in.inReplyToUid() != null && in.inReplyToFolder() != null) {
            try {
                inReplyTo = client.read(s, in.inReplyToFolder(), in.inReplyToUid()).messageId();
            } catch (Exception ignored) {
                // la risposta parte comunque, senza intestazioni di thread
            }
        }
        client.send(s, in, files, signature, inReplyTo);
    }

    // ---------- interni ----------

    private UserMailbox load(UUID userId) {
        return mailboxes.findByUserId(userId)
                .orElseThrow(() -> new NotFoundException("Casella email non configurata"));
    }

    private MailServerSettings settings(UserMailbox mb) {
        String password = cipher.decrypt(mb.getPasswordEncrypted());
        if (mb.getProvider() != null) {
            ChannelConfig c = mb.getProvider().getConfig();
            return new MailServerSettings(mb.getEmailAddress(), mb.getDisplayName(), mb.getUsername(), password,
                    c.imapHost, c.imapPort, c.imapSecurity, c.smtpHost, c.smtpPort, c.smtpSecurity, c.sentFolder);
        }
        return new MailServerSettings(mb.getEmailAddress(), mb.getDisplayName(), mb.getUsername(), password,
                mb.getImapHost(), mb.getImapPort(), mb.getImapSecurity(), mb.getSmtpHost(), mb.getSmtpPort(),
                mb.getSmtpSecurity(), null);
    }

    private static MailboxView view(UserMailbox mb) {
        Channel p = mb.getProvider();
        ChannelConfig c = p == null ? null : p.getConfig();
        return new MailboxView(true, p == null ? null : p.getId(), p == null ? "Personalizzato" : p.getName(),
                mb.getEmailAddress(), mb.getDisplayName(), mb.getUsername(),
                c == null ? mb.getImapHost() : c.imapHost, c == null ? mb.getImapPort() : c.imapPort,
                c == null ? mb.getImapSecurity() : c.imapSecurity,
                c == null ? mb.getSmtpHost() : c.smtpHost, c == null ? mb.getSmtpPort() : c.smtpPort,
                c == null ? mb.getSmtpSecurity() : c.smtpSecurity,
                mb.getSignature(), mb.getVerifiedAt(), mb.getLastError());
    }

    private static String security(String s) {
        String v = s == null ? "SSL" : s.toUpperCase();
        if (!SECURITY.contains(v)) throw new BusinessException("Sicurezza non valida: usa SSL, STARTTLS o NONE");
        return v;
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
