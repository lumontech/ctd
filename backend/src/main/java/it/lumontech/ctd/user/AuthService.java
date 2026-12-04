package it.lumontech.ctd.user;

import it.lumontech.ctd.common.BusinessException;
import it.lumontech.ctd.common.NotFoundException;
import it.lumontech.ctd.security.JwtService;
import it.lumontech.ctd.user.UserDtos.AuthResponse;
import it.lumontech.ctd.user.UserDtos.TenantSummary;
import it.lumontech.ctd.user.UserDtos.UserProfile;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class AuthService {

    private final AppUserRepository users;
    private final MembershipRepository memberships;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(AppUserRepository users, MembershipRepository memberships,
                       PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.users = users;
        this.memberships = memberships;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse login(String email, String password) {
        AppUser user = users.findByEmailIgnoreCase(email.trim())
                .filter(AppUser::isEnabled)
                .filter(u -> passwordEncoder.matches(password, u.getPasswordHash()))
                .orElseThrow(() -> new BadCredentialsException("Email o password non corretti"));
        List<Membership> all = activeMemberships(user.getId());
        Membership chosen = all.stream()
                .filter(m -> m.getTenant().getId().equals(user.getLastTenantId()))
                .findFirst()
                .orElse(all.isEmpty() ? null : all.getFirst());
        return respond(user, chosen, all);
    }

    @Transactional
    public AuthResponse switchTenant(UUID userId, UUID tenantId) {
        AppUser user = users.findById(userId).orElseThrow(() -> new NotFoundException("Utente non trovato"));
        List<Membership> all = activeMemberships(userId);
        Membership target = all.stream()
                .filter(m -> m.getTenant().getId().equals(tenantId))
                .findFirst()
                .orElseThrow(() -> new BusinessException("Non hai accesso a questo tenant"));
        return respond(user, target, all);
    }

    @Transactional(readOnly = true)
    public UserProfile profile(UUID userId, UUID currentTenantId) {
        AppUser user = users.findById(userId).orElseThrow(() -> new NotFoundException("Utente non trovato"));
        List<Membership> all = activeMemberships(userId);
        Membership current = all.stream().filter(m -> m.getTenant().getId().equals(currentTenantId)).findFirst().orElse(null);
        return toProfile(user, current, all);
    }

    @Transactional
    public void changePassword(UUID userId, String current, String next) {
        AppUser user = users.findById(userId).orElseThrow(() -> new NotFoundException("Utente non trovato"));
        if (!passwordEncoder.matches(current, user.getPasswordHash())) {
            throw new BusinessException("La password attuale non è corretta");
        }
        user.setPasswordHash(passwordEncoder.encode(next));
    }

    @Transactional
    public void updateProfile(UUID userId, String fullName) {
        users.findById(userId).orElseThrow(() -> new NotFoundException("Utente non trovato")).setFullName(fullName.trim());
    }

    private List<Membership> activeMemberships(UUID userId) {
        return memberships.findByUserIdOrderByTenantNameAsc(userId).stream()
                .filter(m -> m.getTenant().isActive())
                .toList();
    }

    private AuthResponse respond(AppUser user, Membership chosen, List<Membership> all) {
        if (chosen != null) {
            user.setLastTenantId(chosen.getTenant().getId());
        }
        JwtService.IssuedToken token = jwtService.issue(user, chosen);
        return new AuthResponse(token.token(), token.expiresAt(), toProfile(user, chosen, all));
    }

    private static UserProfile toProfile(AppUser user, Membership current, List<Membership> all) {
        return new UserProfile(user.getId(), user.getEmail(), user.getFullName(), user.isSuperAdmin(),
                current == null ? null : summary(current),
                all.stream().map(AuthService::summary).toList());
    }

    private static TenantSummary summary(Membership m) {
        return new TenantSummary(m.getTenant().getId(), m.getTenant().getCode(), m.getTenant().getName(), m.getRole());
    }
}
