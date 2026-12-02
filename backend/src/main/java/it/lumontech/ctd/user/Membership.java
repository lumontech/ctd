package it.lumontech.ctd.user;

import it.lumontech.ctd.tenant.Tenant;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Appartenenza utente ↔ tenant con ruolo. È globale: serve a decidere a quali tenant si può accedere. */
@Entity
@Table(name = "membership")
public class Membership {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private AppUser user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id")
    private Tenant tenant;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TenantRole role;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected Membership() {}

    public Membership(AppUser user, Tenant tenant, TenantRole role) {
        this.id = UUID.randomUUID();
        this.user = user;
        this.tenant = tenant;
        this.role = role;
    }

    public UUID getId() { return id; }
    public AppUser getUser() { return user; }
    public Tenant getTenant() { return tenant; }
    public TenantRole getRole() { return role; }
    public void setRole(TenantRole role) { this.role = role; }
    public Instant getCreatedAt() { return createdAt; }
}
