package it.lumontech.ctd.user;

import it.lumontech.ctd.security.CurrentUser;
import it.lumontech.ctd.user.UserDtos.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest req) {
        return authService.login(req.email(), req.password());
    }

    @GetMapping("/me")
    public UserProfile me() {
        CurrentUser u = CurrentUser.get();
        return authService.profile(u.userId(), u.tenantId());
    }

    @PostMapping("/switch-tenant")
    public AuthResponse switchTenant(@Valid @RequestBody SwitchTenantRequest req) {
        return authService.switchTenant(CurrentUser.get().userId(), req.tenantId());
    }

    @PutMapping("/profile")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateProfile(@Valid @RequestBody UpdateProfileRequest req) {
        authService.updateProfile(CurrentUser.get().userId(), req.fullName());
    }

    @PostMapping("/change-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@Valid @RequestBody ChangePasswordRequest req) {
        authService.changePassword(CurrentUser.get().userId(), req.currentPassword(), req.newPassword());
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ProblemDetail badCredentials(BadCredentialsException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }
}
