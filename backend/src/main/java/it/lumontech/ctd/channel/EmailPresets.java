package it.lumontech.ctd.channel;

import java.util.List;

/**
 * Server di posta preimpostati. Fonti: guida Aruba hosting (imaps/smtps.aruba.it) e guida Aruba Business
 * (in/out.postassl.it). Restano modificabili dal pannello Canali.
 */
public final class EmailPresets {

    private EmailPresets() {}

    public record Preset(String code, String name, String description,
                         String imapHost, int imapPort, String smtpHost, int smtpPort) {
        public ChannelConfig toConfig() {
            ChannelConfig c = new ChannelConfig();
            c.preset = code;
            c.imapHost = imapHost;
            c.imapPort = imapPort;
            c.imapSecurity = "SSL";
            c.smtpHost = smtpHost;
            c.smtpPort = smtpPort;
            c.smtpSecurity = "SSL";
            return c;
        }
    }

    public static final List<Preset> ALL = List.of(
            new Preset("ARUBA", "Aruba", "Caselle email su dominio Aruba (hosting classico)",
                    "imaps.aruba.it", 993, "smtps.aruba.it", 465),
            new Preset("ARUBA_BUSINESS", "Aruba Business", "Caselle email Aruba Business",
                    "in.postassl.it", 993, "out.postassl.it", 465),
            new Preset("ARUBA_PEC", "Aruba PEC", "Posta Elettronica Certificata Aruba",
                    "imaps.pec.aruba.it", 993, "smtps.pec.aruba.it", 465));
}
