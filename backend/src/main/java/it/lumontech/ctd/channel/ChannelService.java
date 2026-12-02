package it.lumontech.ctd.channel;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import it.lumontech.ctd.channel.ChannelDtos.*;
import it.lumontech.ctd.common.AppProperties;
import it.lumontech.ctd.common.BusinessException;
import it.lumontech.ctd.common.CredentialCipher;
import it.lumontech.ctd.common.HostGuard;
import it.lumontech.ctd.common.NotFoundException;
import it.lumontech.ctd.shipping.ShipmentService;
import it.lumontech.ctd.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

/** Pannello Canali: configurazione delle API in ingresso/uscita e dei provider email. */
@Service
public class ChannelService {

    private static final Logger log = LoggerFactory.getLogger(ChannelService.class);
    private static final Set<String> RESERVED_HEADERS = Set.of("host", "content-length", "transfer-encoding", "connection");

    private final ChannelRepository channels;
    private final ChannelSyncLogRepository logs;
    private final ShipmentService shipments;
    private final CredentialCipher cipher;
    private final HostGuard hostGuard;
    private final ObjectMapper json;
    private final AppProperties props;
    private final TransactionTemplate tx;

    public ChannelService(ChannelRepository channels, ChannelSyncLogRepository logs, ShipmentService shipments,
                          CredentialCipher cipher, HostGuard hostGuard, ObjectMapper json, AppProperties props,
                          PlatformTransactionManager txManager) {
        this.tx = new TransactionTemplate(txManager);
        this.channels = channels;
        this.logs = logs;
        this.shipments = shipments;
        this.cipher = cipher;
        this.hostGuard = hostGuard;
        this.json = json;
        this.props = props;
    }

    @Transactional
    public List<ChannelView> list() {
        ensureEmailProviders();
        return channels.findAllByOrderByKindAscNameAsc().stream().map(ChannelView::of).toList();
    }

    @Transactional
    public List<Channel> emailProviders() {
        ensureEmailProviders();
        return channels.findByKindOrderByNameAsc(ChannelKind.EMAIL_PROVIDER).stream().filter(Channel::isActive).toList();
    }

    @Transactional(readOnly = true)
    public ChannelView get(UUID id) {
        return ChannelView.of(load(id));
    }

    @Transactional
    public ChannelView create(ChannelInput in) {
        Channel c = new Channel(in.name().trim(), in.kind());
        apply(c, in);
        return ChannelView.of(channels.save(c));
    }

    @Transactional
    public ChannelView update(UUID id, ChannelInput in) {
        Channel c = load(id);
        if (c.getKind() != in.kind()) throw new BusinessException("Il tipo di canale non può essere cambiato");
        c.setName(in.name().trim());
        apply(c, in);
        return ChannelView.of(c);
    }

    @Transactional
    public void delete(UUID id) {
        channels.delete(load(id));
    }

    @Transactional(readOnly = true)
    public List<SyncLogView> logs(UUID id) {
        return logs.findTop50ByChannelIdOrderByStartedAtDesc(id).stream().map(SyncLogView::of).toList();
    }

    /** Prova la mappatura su un JSON incollato dall'utente, senza salvare nulla. */
    public TestResult previewMapping(MappingPreviewInput in) {
        try {
            JsonNode root = json.readTree(in.sampleJson());
            List<JsonNode> items = root.isArray() ? ChannelMapper.items(root, null) : List.of(root);
            return new TestResult(true, "Mappatura applicata", items.size(), preview(items, in.fieldMapping(), in.externalIdPath()), null);
        } catch (BusinessException e) {
            return new TestResult(false, e.getMessage(), 0, List.of(), null);
        } catch (Exception e) {
            return new TestResult(false, "JSON non valido: " + e.getMessage(), 0, List.of(), null);
        }
    }

    /** Chiama l'API esterna di un canale PULL e mostra un'anteprima della mappatura. */
    @Transactional(readOnly = true)
    public TestResult test(UUID id) {
        Channel c = load(id);
        if (c.getKind() != ChannelKind.PULL_API) throw new BusinessException("Il test di chiamata vale solo per i canali PULL");
        try {
            String body = fetch(c);
            JsonNode root = json.readTree(body);
            List<JsonNode> items = ChannelMapper.items(root, c.getConfig().itemsPath);
            return new TestResult(true, "Connessione riuscita", items.size(),
                    preview(items, c.getFieldMapping(), c.getConfig().externalIdPath), truncate(body, 4000));
        } catch (Exception e) {
            return new TestResult(false, message(e), 0, List.of(), null);
        }
    }

    /** Importa ora le spedizioni dal canale PULL. Ogni elemento è salvato nella propria transazione. */
    public SyncResult sync(UUID id) {
        Instant started = Instant.now();
        Channel c = tx.execute(st -> loadDetached(id));
        if (c.getKind() != ChannelKind.PULL_API) throw new BusinessException("La sincronizzazione vale solo per i canali PULL");
        int created = 0, updated = 0, failed = 0;
        List<String> errors = new ArrayList<>();
        boolean ok;
        String message;
        try {
            JsonNode root = json.readTree(fetch(c));
            List<JsonNode> items = ChannelMapper.items(root, c.getConfig().itemsPath);
            int max = props.channels().maxItemsPerSync();
            for (JsonNode item : items.subList(0, Math.min(items.size(), max))) {
                try {
                    ChannelMapper.Mapped m = ChannelMapper.map(item, c.getFieldMapping(), c.getConfig().externalIdPath);
                    if (shipments.upsertExternal(c, m.externalId(), m.fields(), "Canale " + c.getName()).created()) created++;
                    else updated++;
                } catch (Exception e) {
                    failed++;
                    if (errors.size() < 5) errors.add(message(e));
                }
            }
            ok = failed == 0;
            message = "Elementi: " + Math.min(items.size(), max) + ", nuovi " + created + ", aggiornati " + updated
                    + (failed > 0 ? ", errori " + failed + " (" + String.join(" | ", errors) + ")" : "")
                    + (items.size() > max ? ". Limite di " + max + " elementi raggiunto" : "");
        } catch (Exception e) {
            ok = false;
            message = message(e);
        }
        final boolean fOk = ok; final int fc = created, fu = updated, ff = failed; final String fm = message;
        tx.executeWithoutResult(st -> recordSync(id, started, fOk, fc, fu, ff, fm));
        return new SyncResult(ok, created, updated, failed, message);
    }

    @Transactional
    public void recordSync(UUID channelId, Instant started, boolean ok, int created, int updated, int failed, String message) {
        channels.findById(channelId).ifPresent(c -> c.recordSync(ok ? "OK" : "ERRORE", truncate(message, 2000)));
        logs.save(new ChannelSyncLog(channelId, started, ok, created, updated, failed, truncate(message, 2000)));
    }

    @Transactional(readOnly = true)
    public Channel loadDetached(UUID id) {
        Channel c = load(id);
        c.getFieldMapping().size();
        return c;
    }

    @Transactional(readOnly = true)
    public Optional<Channel> find(UUID id) {
        return channels.findById(id);
    }

    public String decryptSecret(Channel c) {
        return cipher.decrypt(c.getSecretEncrypted());
    }

    // ---------- interni ----------

    private void apply(Channel c, ChannelInput in) {
        c.setDescription(in.description());
        if (in.active() != null) c.setActive(in.active());
        ChannelConfig cfg = in.config() == null ? new ChannelConfig() : in.config();
        validate(c.getKind(), cfg, in);
        c.setConfig(cfg);
        c.setFieldMapping(in.fieldMapping());
        c.setPollMinutes(c.getKind() == ChannelKind.PULL_API ? in.pollMinutes() : null);
        if (in.secret() != null) c.setSecretEncrypted(in.secret().isEmpty() ? null : cipher.encrypt(in.secret()));
    }

    private void validate(ChannelKind kind, ChannelConfig cfg, ChannelInput in) {
        switch (kind) {
            case PULL_API -> {
                if (cfg.url == null || cfg.url.isBlank()) throw new BusinessException("Indica l'URL dell'API");
                hostGuard.checkUrl(cfg.url);
                if (cfg.method == null) cfg.method = "GET";
                if (!Set.of("GET", "POST").contains(cfg.method)) throw new BusinessException("Metodo ammesso: GET o POST");
                if (cfg.authType == null) cfg.authType = "NONE";
                if (!Set.of("NONE", "BEARER", "HEADER", "BASIC").contains(cfg.authType)) throw new BusinessException("Autenticazione non valida");
                if ("HEADER".equals(cfg.authType) && (cfg.authHeader == null || !cfg.authHeader.matches("[A-Za-z0-9-]+"))) {
                    throw new BusinessException("Indica il nome dell'header per la chiave API");
                }
                if (cfg.headers != null) cfg.headers.keySet().forEach(h -> {
                    if (!h.matches("[A-Za-z0-9-]+") || RESERVED_HEADERS.contains(h.toLowerCase(Locale.ROOT))) {
                        throw new BusinessException("Header non ammesso: " + h);
                    }
                });
            }
            case EMAIL_PROVIDER -> {
                if (cfg.imapHost == null || cfg.smtpHost == null || cfg.imapPort == null || cfg.smtpPort == null) {
                    throw new BusinessException("Indica server e porte IMAP e SMTP");
                }
                hostGuard.checkHost(cfg.imapHost);
                hostGuard.checkHost(cfg.smtpHost);
                if (cfg.imapSecurity == null) cfg.imapSecurity = "SSL";
                if (cfg.smtpSecurity == null) cfg.smtpSecurity = "SSL";
                if (cfg.preset == null) cfg.preset = "CUSTOM";
            }
            case PUSH_API -> { }
        }
    }

    private void ensureEmailProviders() {
        if (channels.existsByKind(ChannelKind.EMAIL_PROVIDER)) return;
        for (EmailPresets.Preset p : EmailPresets.ALL) {
            Channel c = new Channel(p.name(), ChannelKind.EMAIL_PROVIDER);
            c.setDescription(p.description());
            c.setConfig(p.toConfig());
            channels.save(c);
        }
    }

    private String fetch(Channel c) {
        ChannelConfig cfg = c.getConfig();
        hostGuard.checkUrl(cfg.url);
        HttpClient http = HttpClient.newBuilder()
                .connectTimeout(props.channels().httpTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(props.channels().httpTimeout());
        RestClient client = RestClient.builder().requestFactory(factory).build();
        String secret = c.getSecretEncrypted() == null ? null : cipher.decrypt(c.getSecretEncrypted());
        RestClient.RequestBodySpec req = client.method(org.springframework.http.HttpMethod.valueOf(cfg.method))
                .uri(cfg.url)
                .accept(MediaType.APPLICATION_JSON)
                .headers(h -> {
                    if (cfg.headers != null) cfg.headers.forEach(h::set);
                    switch (cfg.authType == null ? "NONE" : cfg.authType) {
                        case "BEARER" -> h.setBearerAuth(Objects.requireNonNullElse(secret, ""));
                        case "HEADER" -> h.set(cfg.authHeader, Objects.requireNonNullElse(secret, ""));
                        case "BASIC" -> h.setBasicAuth(Objects.requireNonNullElse(cfg.username, ""),
                                Objects.requireNonNullElse(secret, ""), StandardCharsets.UTF_8);
                        default -> { }
                    }
                });
        if ("POST".equals(cfg.method) && cfg.body != null) {
            req.contentType(MediaType.APPLICATION_JSON).body(cfg.body);
        }
        String body = req.retrieve().body(String.class);
        if (body == null || body.isBlank()) throw new BusinessException("Risposta vuota dall'API");
        if (body.length() > 20_000_000) throw new BusinessException("Risposta troppo grande");
        return body;
    }

    private static List<Map<String, Object>> preview(List<JsonNode> items, Map<String, String> mapping, String extPath) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (JsonNode item : items.subList(0, Math.min(5, items.size()))) {
            ChannelMapper.Mapped m = ChannelMapper.map(item, mapping, extPath);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("externalId", m.externalId());
            row.putAll(m.fields());
            out.add(row);
        }
        return out;
    }

    private Channel load(UUID id) {
        return channels.findById(id).orElseThrow(() -> new NotFoundException("Canale non trovato"));
    }

    private static String message(Exception e) {
        String m = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        return truncate(m, 500);
    }

    static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max) + "…";
    }

    /** Usato dal job: esegue la sincronizzazione dei canali scaduti, ciascuno nel proprio tenant. */
    void syncDue() {
        List<Channel> due = TenantContext.callAs(TenantContext.ROOT, () -> tx.execute(st -> dueChannels(Instant.now())));
        for (Channel c : due) {
            try {
                TenantContext.runAs(c.getTenantId(), () -> sync(c.getId()));
            } catch (Exception e) {
                log.warn("Sincronizzazione canale {} fallita: {}", c.getId(), e.getMessage());
            }
        }
    }

    @Transactional(readOnly = true)
    public List<Channel> dueChannels(Instant now) {
        return channels.findByKindAndActiveTrue(ChannelKind.PULL_API).stream()
                .filter(c -> c.getPollMinutes() != null)
                .filter(c -> c.getLastSyncAt() == null || c.getLastSyncAt().plusSeconds(c.getPollMinutes() * 60L).isBefore(now))
                .toList();
    }
}
