package it.lumontech.ctd.mail;

import it.lumontech.ctd.common.AppProperties;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** Invio email asincrono; se {@code app.mail.enabled=false} i messaggi vengono solo registrati nel log. */
@Service
public class MailService {

    private static final Logger log = LoggerFactory.getLogger(MailService.class);

    private final JavaMailSender sender;
    private final AppProperties props;

    public MailService(JavaMailSender sender, AppProperties props) {
        this.sender = sender;
        this.props = props;
    }

    /** Allegato calendario iCalendar (RFC 5545). {@code method} è REQUEST o CANCEL. */
    public record IcsAttachment(String method, String content) {}

    @Async
    public void send(List<String> to, String subject, String htmlBody, IcsAttachment ics) {
        if (to == null || to.isEmpty()) {
            return;
        }
        if (!props.mail().enabled()) {
            log.info("[mail disabilitata] a={} oggetto='{}'", to, subject);
            return;
        }
        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(props.mail().from());
            helper.setTo(to.toArray(String[]::new));
            helper.setSubject(subject);
            helper.setText(htmlBody, true);
            if (ics != null) {
                helper.addAttachment("invito.ics",
                        new ByteArrayResource(ics.content().getBytes(StandardCharsets.UTF_8)),
                        "text/calendar; charset=UTF-8; method=" + ics.method());
            }
            sender.send(message);
            log.debug("Email inviata a {}: {}", to, subject);
        } catch (Exception e) {
            log.error("Invio email fallito a {}: {}", to, e.getMessage());
        }
    }

    public void send(String to, String subject, String htmlBody) {
        send(List.of(to), subject, htmlBody, null);
    }

    public static String escape(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
