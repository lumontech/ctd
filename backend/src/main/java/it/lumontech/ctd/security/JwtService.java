package it.lumontech.ctd.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import it.lumontech.ctd.common.AppProperties;
import it.lumontech.ctd.user.AppUser;
import it.lumontech.ctd.user.Membership;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
public class JwtService {

    public static final String CLAIM_EMAIL = "email";
    public static final String CLAIM_NAME = "name";
    public static final String CLAIM_TENANT = "tid";
    public static final String CLAIM_TENANT_CODE = "tcode";
    public static final String CLAIM_ROLE = "trole";
    public static final String CLAIM_SUPER_ADMIN = "sa";
    public static final String CLAIM_ROLES = "roles";

    private final AppProperties props;
    private final JwtEncoder encoder;

    public JwtService(AppProperties props) {
        this.props = props;
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(secretKey(props)));
    }

    static SecretKey secretKey(AppProperties props) {
        byte[] bytes = props.security().jwtSecret().getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("app.security.jwt-secret deve essere lungo almeno 32 byte");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    public record IssuedToken(String token, Instant expiresAt) {}

    /** Emette un token per l'utente; {@code membership} può essere null se l'utente non ha tenant. */
    public IssuedToken issue(AppUser user, Membership membership) {
        Instant now = Instant.now();
        Instant exp = now.plus(props.security().jwtTtl());
        List<String> roles = new ArrayList<>();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(props.security().issuer())
                .subject(user.getId().toString())
                .issuedAt(now)
                .expiresAt(exp)
                .claim(CLAIM_EMAIL, user.getEmail())
                .claim(CLAIM_NAME, user.getFullName())
                .claim(CLAIM_SUPER_ADMIN, user.isSuperAdmin());
        if (membership != null) {
            claims.claim(CLAIM_TENANT, membership.getTenant().getId().toString())
                    .claim(CLAIM_TENANT_CODE, membership.getTenant().getCode())
                    .claim(CLAIM_ROLE, membership.getRole().name());
            roles.add(membership.getRole().name());
        }
        if (user.isSuperAdmin()) {
            roles.add("SUPER_ADMIN");
        }
        claims.claim(CLAIM_ROLES, roles);
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
        return new IssuedToken(token, exp);
    }
}
