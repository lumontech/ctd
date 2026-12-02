package it.lumontech.ctd.apipanel;

import it.lumontech.ctd.apipanel.ApiKeyService.*;
import it.lumontech.ctd.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** Pannello API: gestione chiavi e statistiche di utilizzo (solo amministratori del tenant). */
@RestController
@RequestMapping("/api/api-keys")
@PreAuthorize("hasRole('ADMIN')")
public class ApiKeyController {

    private final ApiKeyService service;

    public ApiKeyController(ApiKeyService service) {
        this.service = service;
    }

    @GetMapping
    public List<KeyView> list() {
        return service.list();
    }

    @GetMapping("/scopes")
    public List<String> scopes() {
        return ApiScope.ALL;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedKey create(@Valid @RequestBody KeyInput in) {
        return service.create(in, CurrentUser.get().fullName());
    }

    @PutMapping("/{id}")
    public KeyView update(@PathVariable UUID id, @Valid @RequestBody KeyInput in) {
        return service.update(id, in);
    }

    @PostMapping("/{id}/revoke")
    public KeyView revoke(@PathVariable UUID id) {
        return service.setActive(id, false);
    }

    @PostMapping("/{id}/activate")
    public KeyView activate(@PathVariable UUID id) {
        return service.setActive(id, true);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    @GetMapping("/usage")
    public Usage usage(@RequestParam(defaultValue = "30") int days) {
        return service.usage(days);
    }
}
