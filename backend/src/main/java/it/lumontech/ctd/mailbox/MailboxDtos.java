package it.lumontech.ctd.mailbox;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class MailboxDtos {
    private MailboxDtos() {}

    public record ProviderView(UUID id, String name, String description, String preset,
                               String imapHost, Integer imapPort, String smtpHost, Integer smtpPort) {}

    /** {@code providerId} null = server personalizzato. {@code password} null in modifica = invariata. */
    public record MailboxInput(UUID providerId,
                               @NotBlank @Email @Size(max = 254) String emailAddress,
                               @Size(max = 200) String displayName,
                               @Size(max = 254) String username,
                               String password,
                               String imapHost, Integer imapPort, String imapSecurity,
                               String smtpHost, Integer smtpPort, String smtpSecurity,
                               String signature) {}

    public record MailboxView(boolean configured, UUID providerId, String providerName, String emailAddress,
                              String displayName, String username, String imapHost, Integer imapPort, String imapSecurity,
                              String smtpHost, Integer smtpPort, String smtpSecurity, String signature,
                              Instant verifiedAt, String lastError) {
        static MailboxView empty() {
            return new MailboxView(false, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
        }
    }

    public record TestResult(boolean imapOk, boolean smtpOk, String message) {}

    public record FolderView(String name, String fullName, int unread, int total, String role) {}

    public record Address(String name, String email) {}

    public record MessageSummary(long uid, String subject, Address from, List<Address> to, Instant date,
                                 boolean seen, boolean flagged, boolean hasAttachments) {}

    public record MessagePage(String folder, int total, int page, int size, List<MessageSummary> messages) {}

    public record AttachmentView(int index, String filename, String contentType, int size) {}

    public record MessageDetail(long uid, String folder, String subject, Address from, List<Address> to, List<Address> cc,
                                Instant date, String html, String text, List<AttachmentView> attachments,
                                String messageId, boolean seen, boolean flagged) {}

    public record SendInput(@Size(min = 1) List<@Email String> to, List<@Email String> cc, List<@Email String> bcc,
                            @Size(max = 500) String subject, String html,
                            String inReplyToFolder, Long inReplyToUid) {}

    public record FlagInput(Boolean seen, Boolean flagged) {}
}
