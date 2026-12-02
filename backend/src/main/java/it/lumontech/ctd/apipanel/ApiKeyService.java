package it.lumontech.ctd.apipanel;

import it.lumontech.ctd.channel.Channel;
import it.lumontech.ctd.channel.ChannelKind;
import it.lumontech.ctd.channel.ChannelRepository;
import it.lumontech.ctd.common.AppProperties;
import it.lumontech.ctd.common.BusinessException;
import it.lumontech.ctd.common.NotFoundException;
import it.lumontech.ctd.tenant.TenantContext;
import it.lumontech.ctd.tenant.TenantRepository;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class ApiKeyService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String ALPHABET = "abcdefghijkmnopqrstuvwxyz23456789";

    public record Resolved(ApiPrincipal principal, List<String> scopes) {}

    public record KeyInput(@NotBlank @Size(max = 150) String name, @NotEmpty List<String> scopes, UUID channelId, Instant expiresAt) {}

    public record KeyView(UUID id, String name, String prefix, List<String> scopes, UUID channelId, String channelName,
                          boolean active, Instant expiresAt, Instant lastUsedAt, String createdBy, Instant createdAt) {
        static KeyView of(ApiKey k) {
            return new KeyView(k.getId(), k.getName(), k.getPrefix(), k.getScopes(),
                    k.getChannel() == null ? null : k.getChannel().getId(),
                    k.getChannel() == null ? null : k.getChannel().getName(),
                    k.isActive(), k.getExpiresAt(), k.getLastUsedAt(), k.getCreatedBy(), k.getCreatedAt());
        }
    }

    /** La chiave completa è restituita solo alla creazione. */
    public record CreatedKey(KeyView key, String secret) {}

    public record DayCount(LocalDate day, long calls, long errors) {}

    public record KeyCount(UUID keyId, String name, long calls, long errors, Double avgMs) {}

    public record CallView(Instant at, String keyName, String method, String path, int status, long durationMs) {}

    public record Usage(long totalCalls, long errorCalls, List<DayCount> perDay, List<KeyCount> perKey, List<CallView> recent) {}

    private final ApiKeyRepository keys;
    private final ChannelRepository channels;
    private final TenantRepository tenants;
    private final JdbcTemplate jdbc;
    private final AppProperties props;

    public ApiKeyService(ApiKeyRepository keys, ChannelRepository channels, TenantRepository tenants,
                         JdbcTemplate jdbc, AppProperties props) {
        this.keys = keys;
        this.channels = channels;
        this.tenants = tenants;
        this.jdbc = jdbc;
        this.props = props;
    }

    @Transactional(readOnly = true)
    public List<KeyView> list() {
        return keys.findAllByOrderByCreatedAtDesc().stream().map(KeyView::of).toList();
    }

    @Transactional
    public CreatedKey create(KeyInput in, String createdBy) {
        List<String> scopes = validScopes(in.scopes());
        Channel channel = null;
        if (in.channelId() != null) {
            channel = channels.findById(in.channelId()).orElseThrow(() -> new NotFoundException("Canale non trovato"));
            if (channel.getKind() != ChannelKind.PUSH_API) throw new BusinessException("Le chiavi si collegano solo ai canali PUSH");
        }
        if (in.expiresAt() != null && in.expiresAt().isBefore(Instant.now())) throw new BusinessException("Scadenza nel passato");
        String prefix = random(8);
        String secret = "ctd_" + prefix + "_" + random(32);
        ApiKey k = keys.save(new ApiKey(in.name().trim(), prefix, sha256(secret), scopes, channel, in.expiresAt(), createdBy));
        return new CreatedKey(KeyView.of(k), secret);
    }

    @Transactional
    public KeyView update(UUID id, KeyInput in) {
        ApiKey k = load(id);
        k.setName(in.name().trim());
        k.setScopes(validScopes(in.scopes()));
        return KeyView.of(k);
    }

    @Transactional
    public KeyView setActive(UUID id, boolean active) {
        ApiKey k = load(id);
        k.setActive(active);
        return KeyView.of(k);
    }

    @Transactional
    public void delete(UUID id) {
        keys.delete(load(id));
    }

    /** Verifica la chiave in chiaro: lookup per prefisso (tutti i tenant) e confronto dell'hash a tempo costante. */
    public Optional<Resolved> authenticate(String raw) {
        String[] parts = raw.split("_");
        if (parts.length != 3 || !parts[0].equals("ctd") || parts[1].length() != 8) return Optional.empty();
        return TenantContext.callAs(TenantContext.ROOT, () -> lookup(parts[1], raw));
    }

    @Transactional(readOnly = true)
    public Optional<Resolved> lookup(String prefix, String raw) {
        return keys.findByPrefix(prefix)
                .filter(k -> MessageDigest.isEqual(k.getKeyHash().getBytes(StandardCharsets.US_ASCII),
                        sha256(raw).getBytes(StandardCharsets.US_ASCII)))
                .filter(k -> k.isUsable(Instant.now()))
                .filter(k -> tenants.findById(k.getTenantId()).map(t -> t.isActive()).orElse(false))
                .map(k -> new Resolved(new ApiPrincipal(k.getId(), k.getName(), k.getTenantId(),
                        k.getChannel() == null ? null : k.getChannel().getId()), List.copyOf(k.getScopes())));
    }

    /** Statistiche di utilizzo del tenant corrente. */
    public Usage usage(int days) {
        UUID tenant = TenantContext.require();
        Timestamp since = Timestamp.from(Instant.now().minus(Math.max(1, Math.min(days, 365)), ChronoUnit.DAYS));
        Long total = jdbc.queryForObject("select count(*) from amm.api_usage_log where tenant_id = ? and at >= ?", Long.class, tenant, since);
        Long errors = jdbc.queryForObject("select count(*) from amm.api_usage_log where tenant_id = ? and at >= ? and status >= 400", Long.class, tenant, since);
        List<DayCount> perDay = jdbc.query("""
                select cast(at at time zone 'Europe/Rome' as date) d, count(*) c, count(*) filter (where status >= 400) e
                from amm.api_usage_log where tenant_id = ? and at >= ? group by d order by d""",
                (rs, i) -> new DayCount(rs.getDate("d").toLocalDate(), rs.getLong("c"), rs.getLong("e")), tenant, since);
        List<KeyCount> perKey = jdbc.query("""
                select l.api_key_id, coalesce(k.name, '(eliminata)') name, count(*) c,
                       count(*) filter (where l.status >= 400) e, avg(l.duration_ms) avg_ms
                from amm.api_usage_log l left join amm.api_key k on k.id = l.api_key_id
                where l.tenant_id = ? and l.at >= ? group by l.api_key_id, k.name order by c desc""",
                (rs, i) -> new KeyCount(rs.getObject("api_key_id", UUID.class), rs.getString("name"), rs.getLong("c"),
                        rs.getLong("e"), rs.getObject("avg_ms") == null ? null : rs.getDouble("avg_ms")), tenant, since);
        List<CallView> recent = jdbc.query("""
                select l.at, coalesce(k.name, '(eliminata)') name, l.method, l.path, l.status, l.duration_ms
                from amm.api_usage_log l left join amm.api_key k on k.id = l.api_key_id
                where l.tenant_id = ? order by l.at desc limit 100""",
                (rs, i) -> new CallView(rs.getTimestamp("at").toInstant(), rs.getString("name"), rs.getString("method"),
                        rs.getString("path"), rs.getInt("status"), rs.getLong("duration_ms")), tenant);
        return new Usage(total == null ? 0 : total, errors == null ? 0 : errors, perDay, perKey, recent);
    }

    @Scheduled(cron = "0 15 3 * * *")
    public void purgeOldUsage() {
        jdbc.update("delete from amm.api_usage_log where at < ?",
                Timestamp.from(Instant.now().minus(props.apiPanel().usageRetentionDays(), ChronoUnit.DAYS)));
    }

    private ApiKey load(UUID id) {
        return keys.findById(id).orElseThrow(() -> new NotFoundException("Chiave non trovata"));
    }

    private static List<String> validScopes(List<String> scopes) {
        List<String> out = scopes.stream().distinct().toList();
        out.forEach(s -> {
            if (!ApiScope.ALL.contains(s)) throw new BusinessException("Permesso sconosciuto: " + s);
        });
        return out;
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String random(int n) {
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return sb.toString();
    }
}
