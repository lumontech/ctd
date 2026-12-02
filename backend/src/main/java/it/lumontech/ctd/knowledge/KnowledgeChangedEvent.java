package it.lumontech.ctd.knowledge;

import java.util.UUID;

public record KnowledgeChangedEvent(UUID tenantId, UUID noteId, boolean deleted) {}
