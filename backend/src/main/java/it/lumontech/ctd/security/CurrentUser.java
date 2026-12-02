package it.lumontech.ctd.security;

import it.lumontech.ctd.user.TenantRole;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.Optional;
import java.util.UUID;

/** Identità dell'utente autenticato tramite JWT, con il tenant attivo. */
public record CurrentUser(UUID userId, String email, String fullName, UUID tenantId, TenantRole role, boolean superAdmin) {

    public static Optional<CurrentUser> find() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken token) {
            return Optional.of(from(token.getToken()));
        }
        return Optional.empty();
    }

    public static CurrentUser get() {
        return find().orElseThrow(() -> new IllegalStateException("Nessun utente autenticato"));
    }

    static CurrentUser from(Jwt jwt) {
        String tid = jwt.getClaimAsString(JwtService.CLAIM_TENANT);
        String role = jwt.getClaimAsString(JwtService.CLAIM_ROLE);
        Boolean sa = jwt.getClaim(JwtService.CLAIM_SUPER_ADMIN);
        return new CurrentUser(
                UUID.fromString(jwt.getSubject()),
                jwt.getClaimAsString(JwtService.CLAIM_EMAIL),
                jwt.getClaimAsString(JwtService.CLAIM_NAME),
                tid == null ? null : UUID.fromString(tid),
                role == null ? null : TenantRole.valueOf(role),
                Boolean.TRUE.equals(sa));
    }
}
