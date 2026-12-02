package it.lumontech.ctd.common;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String publicUrl,
        Security security,
        Mail mail,
        Bootstrap bootstrap,
        ApiPanel apiPanel,
        Ai ai,
        Channels channels) {

    public record Security(String jwtSecret, Duration jwtTtl, String issuer, String encryptionKey) {}

    public record Mail(boolean enabled, String from) {}

    public record Bootstrap(String adminEmail, String adminPassword, String tenantCode, String tenantName) {}

    public record ApiPanel(int rateLimitPerMinute, int usageRetentionDays) {}

    public record Ai(int searchTopK, double similarityThreshold) {}

    /** allowPrivateHosts: consente URL/server su reti private (solo in sviluppo). */
    public record Channels(boolean allowPrivateHosts, Duration httpTimeout, int maxItemsPerSync) {}
}
