package it.lumontech.ctd.shipping;

import java.util.UUID;

/** Pubblicato dopo ogni modifica di una spedizione (usato per l'indicizzazione semantica). */
public record ShipmentChangedEvent(UUID tenantId, UUID shipmentId, boolean deleted) {}
