package it.lumontech.ctd.mailbox;

import it.lumontech.ctd.common.BusinessException;
import it.lumontech.ctd.common.NotFoundException;
import it.lumontech.ctd.mailbox.MailboxDtos.*;
import it.lumontech.ctd.mailbox.MailboxDtos.Address;
import jakarta.mail.*;
import jakarta.mail.internet.*;
import jakarta.mail.search.*;
import org.eclipse.angus.mail.imap.IMAPFolder;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

/** Accesso IMAP (lettura) e SMTP (invio) alla casella dell'utente. Ogni operazione apre e chiude la connessione. */
@Component
public class MailboxClient {

    private static final String TIMEOUT = "20000";
    private static final List<String> SENT_NAMES = List.of("Sent", "INBOX.Sent", "Posta inviata", "INBOX.Posta inviata",
            "Sent Items", "Sent Messages", "Inviata", "Inviati");
    private static final List<String> TRASH_NAMES = List.of("Trash", "INBOX.Trash", "Cestino", "INBOX.Cestino", "Deleted Items");

    @FunctionalInterface
    private interface StoreAction<T> {
        T apply(Store store) throws Exception;
    }

    // ---------- connessione ----------

    public void testImap(MailServerSettings s) {
        withStore(s, store -> {
            store.getFolder("INBOX").getMessageCount();
            return null;
        });
    }

    public void testSmtp(MailServerSettings s) {
        try {
            Session session = smtpSession(s);
            try (Transport t = session.getTransport("smtp")) {
                t.connect(s.smtpHost(), s.smtpPort(), s.username(), s.password());
            }
        } catch (AuthenticationFailedException e) {
            throw new BusinessException("SMTP: autenticazione fallita (controlla utente e password)");
        } catch (MessagingException e) {
            throw new BusinessException("SMTP: " + rootMessage(e));
        }
    }

    // ---------- lettura ----------

    public List<FolderView> folders(MailServerSettings s) {
        return withStore(s, store -> {
            List<FolderView> out = new ArrayList<>();
            for (Folder f : store.getDefaultFolder().list("*")) {
                if ((f.getType() & Folder.HOLDS_MESSAGES) == 0) continue;
                out.add(new FolderView(f.getName(), f.getFullName(), f.getUnreadMessageCount(), f.getMessageCount(), role(f)));
            }
            out.sort(Comparator.comparing((FolderView v) -> v.role() == null ? 9 : roleOrder(v.role())).thenComparing(FolderView::fullName));
            return out;
        });
    }

    public MessagePage list(MailServerSettings s, String folderName, int page, int size, String query) {
        return withStore(s, store -> {
            IMAPFolder folder = open(store, folderName, Folder.READ_ONLY);
            try {
                Message[] msgs;
                int total;
                if (query != null && !query.isBlank()) {
                    SearchTerm term = new OrTerm(new SearchTerm[]{
                            new SubjectTerm(query), new FromStringTerm(query), new BodyTerm(query)});
                    Message[] found = folder.search(term);
                    total = found.length;
                    int end = Math.max(0, total - page * size);
                    int start = Math.max(0, end - size);
                    msgs = Arrays.copyOfRange(found, start, end);
                } else {
                    total = folder.getMessageCount();
                    int end = total - page * size;
                    int start = Math.max(1, end - size + 1);
                    msgs = end < 1 ? new Message[0] : folder.getMessages(start, end);
                }
                FetchProfile fp = new FetchProfile();
                fp.add(FetchProfile.Item.ENVELOPE);
                fp.add(FetchProfile.Item.FLAGS);
                fp.add(FetchProfile.Item.CONTENT_INFO);
                fp.add(UIDFolder.FetchProfileItem.UID);
                folder.fetch(msgs, fp);
                List<MessageSummary> list = new ArrayList<>();
                for (int i = msgs.length - 1; i >= 0; i--) {
                    Message m = msgs[i];
                    list.add(new MessageSummary(folder.getUID(m), decode(m.getSubject()), first(m.getFrom()),
                            addresses(m.getRecipients(Message.RecipientType.TO)), date(m),
                            m.isSet(Flags.Flag.SEEN), m.isSet(Flags.Flag.FLAGGED), m.isMimeType("multipart/mixed")));
                }
                return new MessagePage(folder.getFullName(), total, page, size, list);
            } finally {
                folder.close(false);
            }
        });
    }

    public MessageDetail read(MailServerSettings s, String folderName, long uid) {
        return withStore(s, store -> {
            IMAPFolder folder = open(store, folderName, Folder.READ_WRITE);
            try {
                Message m = message(folder, uid);
                Parsed p = new Parsed();
                parse(m, p);
                m.setFlag(Flags.Flag.SEEN, true);
                String[] ids = m.getHeader("Message-ID");
                return new MessageDetail(uid, folder.getFullName(), decode(m.getSubject()), first(m.getFrom()),
                        addresses(m.getRecipients(Message.RecipientType.TO)), addresses(m.getRecipients(Message.RecipientType.CC)),
                        date(m), p.html, p.text, p.attachments, ids == null ? null : ids[0], true, m.isSet(Flags.Flag.FLAGGED));
            } finally {
                folder.close(false);
            }
        });
    }

    public record AttachmentData(String filename, String contentType, byte[] data) {}

    public AttachmentData attachment(MailServerSettings s, String folderName, long uid, int index) {
        return withStore(s, store -> {
            IMAPFolder folder = open(store, folderName, Folder.READ_ONLY);
            try {
                Parsed p = new Parsed();
                p.keepData = index;
                parse(message(folder, uid), p);
                if (p.data == null) throw new NotFoundException("Allegato non trovato");
                AttachmentView a = p.attachments.get(index);
                return new AttachmentData(a.filename(), a.contentType(), p.data);
            } finally {
                folder.close(false);
            }
        });
    }

    public void setFlags(MailServerSettings s, String folderName, long uid, FlagInput in) {
        withStore(s, store -> {
            IMAPFolder folder = open(store, folderName, Folder.READ_WRITE);
            try {
                Message m = message(folder, uid);
                if (in.seen() != null) m.setFlag(Flags.Flag.SEEN, in.seen());
                if (in.flagged() != null) m.setFlag(Flags.Flag.FLAGGED, in.flagged());
                return null;
            } finally {
                folder.close(false);
            }
        });
    }

    /** Sposta nel cestino; se il messaggio è già nel cestino lo elimina definitivamente. */
    public void delete(MailServerSettings s, String folderName, long uid) {
        withStore(s, store -> {
            IMAPFolder folder = open(store, folderName, Folder.READ_WRITE);
            try {
                Message m = message(folder, uid);
                Folder trash = special(store, "\\Trash", TRASH_NAMES);
                if (trash != null && !trash.getFullName().equals(folder.getFullName())) {
                    folder.copyMessages(new Message[]{m}, trash);
                }
                m.setFlag(Flags.Flag.DELETED, true);
                folder.close(true);
                return null;
            } finally {
                if (folder.isOpen()) folder.close(false);
            }
        });
    }

    // ---------- invio ----------

    public void send(MailServerSettings s, SendInput in, List<MultipartFile> files, String signatureHtml, String inReplyTo) {
        try {
            Session session = smtpSession(s);
            MimeMessage msg = new MimeMessage(session);
            msg.setFrom(new InternetAddress(s.email(), s.displayName() == null ? s.email() : s.displayName(), "UTF-8"));
            msg.setRecipients(Message.RecipientType.TO, parse(in.to()));
            if (in.cc() != null && !in.cc().isEmpty()) msg.setRecipients(Message.RecipientType.CC, parse(in.cc()));
            if (in.bcc() != null && !in.bcc().isEmpty()) msg.setRecipients(Message.RecipientType.BCC, parse(in.bcc()));
            msg.setSubject(in.subject() == null ? "" : in.subject(), "UTF-8");
            msg.setSentDate(new Date());
            if (inReplyTo != null) {
                msg.setHeader("In-Reply-To", inReplyTo);
                msg.setHeader("References", inReplyTo);
            }
            String html = (in.html() == null ? "" : in.html()) + (signatureHtml == null ? "" : "<br><br>" + signatureHtml);
            MimeBodyPart body = new MimeBodyPart();
            body.setContent(html, "text/html; charset=UTF-8");
            MimeMultipart mp = new MimeMultipart("mixed");
            mp.addBodyPart(body);
            if (files != null) {
                for (MultipartFile f : files) {
                    if (f.isEmpty()) continue;
                    MimeBodyPart att = new MimeBodyPart();
                    att.setDataHandler(new jakarta.activation.DataHandler(
                            new jakarta.mail.util.ByteArrayDataSource(f.getBytes(),
                                    f.getContentType() == null ? "application/octet-stream" : f.getContentType())));
                    att.setFileName(MimeUtility.encodeText(Objects.requireNonNullElse(f.getOriginalFilename(), "allegato"), "UTF-8", null));
                    mp.addBodyPart(att);
                }
            }
            msg.setContent(mp);
            msg.saveChanges();
            try (Transport t = session.getTransport("smtp")) {
                t.connect(s.smtpHost(), s.smtpPort(), s.username(), s.password());
                t.sendMessage(msg, msg.getAllRecipients());
            }
            saveToSent(s, msg);
        } catch (BusinessException e) {
            throw e;
        } catch (AuthenticationFailedException e) {
            throw new BusinessException("SMTP: autenticazione fallita");
        } catch (Exception e) {
            throw new BusinessException("Invio non riuscito: " + rootMessage(e));
        }
    }

    /** Molti server (incluso Aruba) non salvano da soli la copia inviata: la aggiungiamo via IMAP. */
    private void saveToSent(MailServerSettings s, MimeMessage msg) {
        try {
            withStore(s, store -> {
                Folder sent = s.sentFolder() != null && !s.sentFolder().isBlank()
                        ? store.getFolder(s.sentFolder()) : special(store, "\\Sent", SENT_NAMES);
                if (sent != null && sent.exists()) {
                    msg.setFlag(Flags.Flag.SEEN, true);
                    sent.appendMessages(new Message[]{msg});
                }
                return null;
            });
        } catch (Exception ignored) {
            // l'email è comunque partita
        }
    }

    // ---------- interni ----------

    private <T> T withStore(MailServerSettings s, StoreAction<T> action) {
        Store store = null;
        try {
            String protocol = "SSL".equalsIgnoreCase(s.imapSecurity()) ? "imaps" : "imap";
            Properties p = new Properties();
            p.put("mail.store.protocol", protocol);
            p.put("mail." + protocol + ".host", s.imapHost());
            p.put("mail." + protocol + ".port", String.valueOf(s.imapPort()));
            p.put("mail." + protocol + ".connectiontimeout", TIMEOUT);
            p.put("mail." + protocol + ".timeout", TIMEOUT);
            p.put("mail." + protocol + ".writetimeout", TIMEOUT);
            if ("SSL".equalsIgnoreCase(s.imapSecurity())) p.put("mail.imaps.ssl.checkserveridentity", "true");
            if ("STARTTLS".equalsIgnoreCase(s.imapSecurity())) {
                p.put("mail.imap.starttls.enable", "true");
                p.put("mail.imap.starttls.required", "true");
                p.put("mail.imap.ssl.checkserveridentity", "true");
            }
            store = Session.getInstance(p).getStore(protocol);
            store.connect(s.imapHost(), s.imapPort(), s.username(), s.password());
            return action.apply(store);
        } catch (BusinessException e) {
            throw e;
        } catch (AuthenticationFailedException e) {
            throw new BusinessException("IMAP: autenticazione fallita (controlla utente e password)");
        } catch (Exception e) {
            throw new BusinessException("IMAP: " + rootMessage(e));
        } finally {
            if (store != null) {
                try {
                    store.close();
                } catch (MessagingException ignored) {
                }
            }
        }
    }

    private static Session smtpSession(MailServerSettings s) {
        Properties p = new Properties();
        p.put("mail.smtp.host", s.smtpHost());
        p.put("mail.smtp.port", String.valueOf(s.smtpPort()));
        p.put("mail.smtp.auth", "true");
        p.put("mail.smtp.connectiontimeout", TIMEOUT);
        p.put("mail.smtp.timeout", TIMEOUT);
        p.put("mail.smtp.writetimeout", TIMEOUT);
        if ("SSL".equalsIgnoreCase(s.smtpSecurity())) {
            p.put("mail.smtp.ssl.enable", "true");
            p.put("mail.smtp.ssl.checkserveridentity", "true");
        } else if ("STARTTLS".equalsIgnoreCase(s.smtpSecurity())) {
            p.put("mail.smtp.starttls.enable", "true");
            p.put("mail.smtp.starttls.required", "true");
            p.put("mail.smtp.ssl.checkserveridentity", "true");
        }
        return Session.getInstance(p);
    }

    private static IMAPFolder open(Store store, String name, int mode) throws MessagingException {
        Folder f = store.getFolder(name == null || name.isBlank() ? "INBOX" : name);
        if (!f.exists()) throw new NotFoundException("Cartella non trovata: " + name);
        f.open(mode);
        return (IMAPFolder) f;
    }

    private static Message message(IMAPFolder folder, long uid) throws MessagingException {
        Message m = folder.getMessageByUID(uid);
        if (m == null) throw new NotFoundException("Messaggio non trovato");
        return m;
    }

    private static Folder special(Store store, String attribute, List<String> names) throws MessagingException {
        for (Folder f : store.getDefaultFolder().list("*")) {
            if (f instanceof IMAPFolder imf) {
                for (String a : imf.getAttributes()) if (attribute.equalsIgnoreCase(a)) return f;
            }
        }
        for (String n : names) {
            Folder f = store.getFolder(n);
            if (f.exists()) return f;
        }
        return null;
    }

    private static String role(Folder f) throws MessagingException {
        if (f.getFullName().equalsIgnoreCase("INBOX")) return "inbox";
        if (f instanceof IMAPFolder imf) {
            for (String a : imf.getAttributes()) {
                switch (a.toLowerCase(Locale.ROOT)) {
                    case "\\sent": return "sent";
                    case "\\trash": return "trash";
                    case "\\drafts": return "drafts";
                    case "\\junk": return "junk";
                    default: break;
                }
            }
        }
        String n = f.getName().toLowerCase(Locale.ROOT);
        if (n.contains("sent") || n.contains("inviat")) return "sent";
        if (n.contains("trash") || n.contains("cestino") || n.contains("deleted")) return "trash";
        if (n.contains("draft") || n.contains("bozz")) return "drafts";
        if (n.contains("spam") || n.contains("junk")) return "junk";
        return null;
    }

    private static int roleOrder(String role) {
        return switch (role) {
            case "inbox" -> 0;
            case "sent" -> 1;
            case "drafts" -> 2;
            case "junk" -> 3;
            case "trash" -> 4;
            default -> 5;
        };
    }

    private static final class Parsed {
        String html;
        String text;
        List<AttachmentView> attachments = new ArrayList<>();
        int keepData = -1;
        byte[] data;
    }

    private static void parse(Part part, Parsed p) throws Exception {
        String disposition = part.getDisposition();
        String filename = part.getFileName();
        boolean isAttachment = Part.ATTACHMENT.equalsIgnoreCase(disposition)
                || (filename != null && !part.isMimeType("text/plain") && !part.isMimeType("text/html"));
        if (part.isMimeType("multipart/*")) {
            Multipart mp = (Multipart) part.getContent();
            for (int i = 0; i < mp.getCount(); i++) parse(mp.getBodyPart(i), p);
        } else if (part.isMimeType("message/rfc822") && !isAttachment) {
            parse((Part) part.getContent(), p);
        } else if (!isAttachment && part.isMimeType("text/html") && p.html == null) {
            p.html = part.getContent().toString();
        } else if (!isAttachment && part.isMimeType("text/plain") && p.text == null) {
            p.text = part.getContent().toString();
        } else if (isAttachment || filename != null || !part.isMimeType("text/*")) {
            int index = p.attachments.size();
            String name = filename == null ? "allegato-" + (index + 1) : decode(filename);
            String type = part.getContentType() == null ? "application/octet-stream" : part.getContentType().split(";")[0].trim();
            int size = part.getSize();
            if (index == p.keepData) {
                try (InputStream in = part.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                    in.transferTo(out);
                    p.data = out.toByteArray();
                    size = p.data.length;
                }
            }
            p.attachments.add(new AttachmentView(index, name, type, size));
        }
    }

    private static InternetAddress[] parse(List<String> list) throws AddressException {
        return InternetAddress.parse(String.join(",", list), true);
    }

    private static Address first(jakarta.mail.Address[] list) {
        List<Address> all = addresses(list);
        return all.isEmpty() ? null : all.getFirst();
    }

    private static List<Address> addresses(jakarta.mail.Address[] list) {
        if (list == null) return List.of();
        List<Address> out = new ArrayList<>();
        for (jakarta.mail.Address a : list) {
            if (a instanceof InternetAddress ia) out.add(new Address(decode(ia.getPersonal()), ia.getAddress()));
            else out.add(new Address(null, a.toString()));
        }
        return out;
    }

    private static Instant date(Message m) throws MessagingException {
        Date d = m.getSentDate() != null ? m.getSentDate() : m.getReceivedDate();
        return d == null ? null : d.toInstant();
    }

    private static String decode(String s) {
        if (s == null) return null;
        try {
            return MimeUtility.decodeText(s);
        } catch (Exception e) {
            return s;
        }
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) t = t.getCause();
        String m = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
        return new String(m.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
    }
}
