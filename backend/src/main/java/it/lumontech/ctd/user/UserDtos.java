package it.lumontech.ctd.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class UserDtos {
    private UserDtos() {}

    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {}

    public record SwitchTenantRequest(@NotNull UUID tenantId) {}

    public record ChangePasswordRequest(@NotBlank String currentPassword, @NotBlank @Size(min = 8, max = 100) String newPassword) {}

    public record UpdateProfileRequest(@NotBlank @Size(max = 200) String fullName) {}

    public record TenantSummary(UUID id, String code, String name, TenantRole role) {}

    public record UserProfile(UUID id, String email, String fullName, boolean superAdmin,
                              TenantSummary currentTenant, List<TenantSummary> tenants) {}

    public record AuthResponse(String token, Instant expiresAt, UserProfile user) {}

    public record MemberView(UUID membershipId, UUID userId, String email, String fullName, TenantRole role,
                             boolean enabled, Instant since) {
        static MemberView of(Membership m) {
            return new MemberView(m.getId(), m.getUser().getId(), m.getUser().getEmail(), m.getUser().getFullName(),
                    m.getRole(), m.getUser().isEnabled(), m.getCreatedAt());
        }
    }

    public record AddMemberRequest(@NotBlank @Email String email, @Size(max = 200) String fullName, @NotNull TenantRole role,
                                   @Size(min = 8, max = 100) String password) {}

    /** Esito dell'aggiunta: la password temporanea è valorizzata solo se generata dal sistema per un nuovo utente. */
    public record AddMemberResponse(MemberView member, String temporaryPassword) {}

    public record UpdateMemberRequest(@NotNull TenantRole role) {}

    public record TenantView(UUID id, String code, String name, boolean active, Instant createdAt, long members) {}

    public record UpdateTenantRequest(@NotBlank @Size(max = 200) String name) {}

    public record CreateTenantRequest(
            @NotBlank @Size(max = 50) @jakarta.validation.constraints.Pattern(regexp = "[a-z0-9-]+", message = "solo minuscole, numeri e trattini") String code,
            @NotBlank @Size(max = 200) String name,
            @NotBlank @Email String ownerEmail,
            @Size(max = 200) String ownerName) {}
}
