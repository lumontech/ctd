package it.lumontech.ctd.tenant;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Tenant corrente legato al thread della richiesta.
 * <p>
 * Ogni entità con {@code @TenantId} viene filtrata automaticamente da Hibernate sul tenant
 * restituito da {@link TenantIdentifierResolver}. {@link #ROOT} disattiva il filtro ed è
 * riservato ai processi di sistema (job schedulati, lookup di chiavi API, RSVP pubblici).
 */
public final class TenantContext {

    /** Nessun tenant: non corrisponde ad alcuna riga, quindi una richiesta senza tenant non vede dati. */
    public static final UUID NONE = new UUID(0L, 0L);
    /** Accesso di sistema trasversale a tutti i tenant. */
    public static final UUID ROOT = new UUID(-1L, -1L);

    private static final ThreadLocal<UUID> CURRENT = new ThreadLocal<>();

    private TenantContext() {}

    public static void set(UUID tenantId) {
        CURRENT.set(tenantId);
    }

    public static Optional<UUID> current() {
        return Optional.ofNullable(CURRENT.get());
    }

    public static UUID require() {
        UUID id = CURRENT.get();
        if (id == null || NONE.equals(id) || ROOT.equals(id)) {
            throw new IllegalStateException("Nessun tenant attivo nel contesto");
        }
        return id;
    }

    public static void clear() {
        CURRENT.remove();
    }

    /** Esegue {@code action} con il tenant indicato, ripristinando poi quello precedente. */
    public static <T> T callAs(UUID tenantId, Supplier<T> action) {
        UUID previous = CURRENT.get();
        CURRENT.set(tenantId);
        try {
            return action.get();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }

    public static void runAs(UUID tenantId, Runnable action) {
        callAs(tenantId, () -> {
            action.run();
            return null;
        });
    }
}
