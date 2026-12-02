package it.lumontech.ctd.apipanel;

import it.lumontech.ctd.common.AppProperties;
import it.lumontech.ctd.tenant.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Autentica le richieste /api/v1/** con l'header {@code X-API-Key} (o {@code Authorization: Bearer ctd_...}),
 * imposta il tenant della chiave, applica il limite di richieste al minuto e registra l'utilizzo.
 */
@Component
public class ApiKeyAuthFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-API-Key";

    private final ApiKeyService keys;
    private final ApiUsageRecorder usage;
    private final int limitPerMinute;
    private final ConcurrentHashMap<String, long[]> windows = new ConcurrentHashMap<>();

    public ApiKeyAuthFilter(ApiKeyService keys, ApiUsageRecorder usage, AppProperties props) {
        this.keys = keys;
        this.usage = usage;
        this.limitPerMinute = props.apiPanel().rateLimitPerMinute();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String raw = request.getHeader(HEADER);
        if (raw == null) {
            String auth = request.getHeader("Authorization");
            if (auth != null && auth.startsWith("Bearer ctd_")) raw = auth.substring(7);
        }
        Optional<ApiKeyService.Resolved> resolved = raw == null ? Optional.empty() : keys.authenticate(raw.trim());
        if (resolved.isEmpty()) {
            error(response, HttpStatus.UNAUTHORIZED, "Chiave API mancante o non valida");
            return;
        }
        ApiKeyService.Resolved key = resolved.get();
        if (!allow(key.principal().keyId().toString())) {
            response.setHeader("Retry-After", "60");
            error(response, HttpStatus.TOO_MANY_REQUESTS, "Limite di " + limitPerMinute + " richieste al minuto superato");
            usage.record(key.principal(), request.getMethod(), request.getRequestURI(), 429, 0);
            return;
        }
        long start = System.nanoTime();
        try {
            TenantContext.set(key.principal().tenantId());
            var auth = new UsernamePasswordAuthenticationToken(key.principal(), null,
                    key.scopes().stream().map(s -> new SimpleGrantedAuthority("SCOPE_" + s)).toList());
            SecurityContextHolder.getContext().setAuthentication(auth);
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
            SecurityContextHolder.clearContext();
            usage.record(key.principal(), request.getMethod(), request.getRequestURI(), response.getStatus(),
                    (System.nanoTime() - start) / 1_000_000);
        }
    }

    /** Finestra fissa di un minuto per chiave (in memoria: valida per singola istanza). */
    private boolean allow(String keyId) {
        long minute = System.currentTimeMillis() / 60_000;
        long[] w = windows.compute(keyId, (k, v) -> {
            if (v == null || v[0] != minute) return new long[]{minute, 1};
            v[1]++;
            return v;
        });
        if (windows.size() > 10_000) windows.entrySet().removeIf(e -> e.getValue()[0] != minute);
        return w[1] <= limitPerMinute;
    }

    private static void error(HttpServletResponse response, HttpStatus status, String detail) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"status\":" + status.value() + ",\"title\":\"" + status.getReasonPhrase()
                + "\",\"detail\":\"" + detail.replace("\"", "'") + "\"}");
    }

    /** Il filtro va usato solo nella catena di sicurezza /api/v1, non come filtro servlet globale. */
    @Configuration
    static class Registration {
        @Bean
        FilterRegistrationBean<ApiKeyAuthFilter> apiKeyFilterRegistration(ApiKeyAuthFilter filter) {
            FilterRegistrationBean<ApiKeyAuthFilter> reg = new FilterRegistrationBean<>(filter);
            reg.setEnabled(false);
            return reg;
        }
    }
}
