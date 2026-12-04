package it.lumontech.ctd.user;

import it.lumontech.ctd.security.CurrentUser;
import it.lumontech.ctd.user.UserDtos.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** Tenant corrente e suoi membri. */
@RestController
@RequestMapping("/api/tenant")
@PreAuthorize("hasRole('VIEWER')")
public class TenantController {

    private final MemberService service;

    public TenantController(MemberService service) {
        this.service = service;
    }

    @GetMapping
    public TenantView current() {
        return service.currentTenant(CurrentUser.get().tenantId());
    }

    @PutMapping
    @PreAuthorize("hasRole('OWNER')")
    public TenantView rename(@Valid @RequestBody UpdateTenantRequest req) {
        return service.renameTenant(CurrentUser.get().tenantId(), req.name());
    }

    @GetMapping("/members")
    public List<MemberView> members() {
        return service.list(CurrentUser.get().tenantId());
    }

    @PostMapping("/members")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public AddMemberResponse add(@Valid @RequestBody AddMemberRequest req) {
        return service.add(CurrentUser.get(), req);
    }

    @PutMapping("/members/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public MemberView update(@PathVariable UUID id, @Valid @RequestBody UpdateMemberRequest req) {
        return service.updateRole(CurrentUser.get(), id, req.role());
    }

    @DeleteMapping("/members/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID id) {
        service.remove(CurrentUser.get(), id);
    }
}
