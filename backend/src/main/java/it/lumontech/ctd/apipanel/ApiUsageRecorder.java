package it.lumontech.ctd.apipanel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

/** Registra ogni chiamata alle API pubbliche (SQL diretto: indipendente dal filtro tenant di Hibernate). */
@Component
public class ApiUsageRecorder {

    private static final Logger log = LoggerFactory.getLogger(ApiUsageRecorder.class);
    private final JdbcTemplate jdbc;

    public ApiUsageRecorder(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void record(ApiPrincipal p, String method, String path, int status, long durationMs) {
        try {
            jdbc.update("insert into amm.api_usage_log (id, tenant_id, api_key_id, method, path, status, duration_ms, at) "
                            + "values (?, ?, ?, ?, ?, ?, ?, ?)",
                    UUID.randomUUID(), p.tenantId(), p.keyId(), method,
                    path.length() > 500 ? path.substring(0, 500) : path, status, durationMs, Timestamp.from(Instant.now()));
            jdbc.update("update amm.api_key set last_used_at = ? where id = ?", Timestamp.from(Instant.now()), p.keyId());
        } catch (Exception e) {
            log.warn("Registrazione utilizzo API fallita: {}", e.getMessage());
        }
    }
}
