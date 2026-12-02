package it.lumontech.ctd.security;

import it.lumontech.ctd.tenant.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** Imposta il tenant della richiesta a partire dal claim {@code tid} del JWT. */
public class TenantContextFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            CurrentUser.find().ifPresentOrElse(
                    u -> TenantContext.set(u.tenantId() != null ? u.tenantId() : TenantContext.NONE),
                    () -> TenantContext.set(TenantContext.NONE));
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }
}
