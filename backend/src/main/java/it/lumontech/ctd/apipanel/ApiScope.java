package it.lumontech.ctd.apipanel;

import java.util.List;

/** Permessi assegnabili a una chiave API (diventano authority SCOPE_xxx). */
public final class ApiScope {
    private ApiScope() {}

    public static final String SHIPMENTS_READ = "shipments:read";
    public static final String SHIPMENTS_WRITE = "shipments:write";
    public static final String CALENDAR_READ = "calendar:read";
    public static final String CALENDAR_WRITE = "calendar:write";

    public static final List<String> ALL = List.of(SHIPMENTS_READ, SHIPMENTS_WRITE, CALENDAR_READ, CALENDAR_WRITE);
}
