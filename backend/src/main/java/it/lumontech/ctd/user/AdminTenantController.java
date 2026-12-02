package it.lumontech.ctd.user;

import it.lumontech.ctd.security.CurrentUser;
import it.lumontech.ctd.user.UserDtos.CreateTenantRequest;
import it.lumontech.ctd.user.UserDtos.TenantView;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** Gestione di tutti i tenant: riservata ai super admin (vedi SecurityConfig). */
@RestController
@RequestMapping("/api/admin/tenants")
public class AdminTenantController {

    private final MemberService service;

    public AdminTenantController(MemberService service) {
        this.service = service;
    }

    @GetMapping
    public List<TenantView> list() {
        return service.allTenants();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TenantView create(@Valid @RequestBody CreateTenantRequest req) {
        return service.createTenant(req, CurrentUser.get().fullName());
    }

    @PostMapping("/{id}/activate")
    public TenantView activate(@PathVariable UUID id) {
        return service.setTenantActive(id, true);
    }

    @PostMapping("/{id}/deactivate")
    public TenantView deactivate(@PathVariable UUID id) {
        return service.setTenantActive(id, false);
    }
}
