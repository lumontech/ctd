package it.lumontech.ctd.apipanel;

import java.util.UUID;

/** Identità di una chiamata autenticata con chiave API. */
public record ApiPrincipal(UUID keyId, String keyName, UUID tenantId, UUID channelId) {}
