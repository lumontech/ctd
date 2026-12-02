package it.lumontech.ctd.mailbox;

/** Parametri effettivi di connessione a una casella (già decifrati). Non va mai serializzato verso il client. */
public record MailServerSettings(String email, String displayName, String username, String password,
                                 String imapHost, int imapPort, String imapSecurity,
                                 String smtpHost, int smtpPort, String smtpSecurity, String sentFolder) {

    @Override
    public String toString() {
        return "MailServerSettings[" + email + " imap=" + imapHost + ":" + imapPort + " smtp=" + smtpHost + ":" + smtpPort + "]";
    }
}
