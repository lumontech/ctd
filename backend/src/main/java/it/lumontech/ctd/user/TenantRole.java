package it.lumontech.ctd.user;

/** Ruolo di un utente all'interno di un tenant, dal più alto al più basso. */
public enum TenantRole {
    OWNER, ADMIN, MEMBER, VIEWER;

    public boolean atLeast(TenantRole other) {
        return this.ordinal() <= other.ordinal();
    }
}
