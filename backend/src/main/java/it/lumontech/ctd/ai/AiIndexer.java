package it.lumontech.ctd.ai;

import it.lumontech.ctd.knowledge.KnowledgeChangedEvent;
import it.lumontech.ctd.knowledge.KnowledgeNote;
import it.lumontech.ctd.knowledge.KnowledgeNoteRepository;
import it.lumontech.ctd.shipping.Shipment;
import it.lumontech.ctd.shipping.ShipmentChangedEvent;
import it.lumontech.ctd.shipping.ShipmentRepository;
import it.lumontech.ctd.shipping.ShipmentService;
import it.lumontech.ctd.tenant.TenantContext;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Mantiene allineato l'indice vettoriale dopo ogni modifica (asincrono, dopo il commit). */
@Component
public class AiIndexer {

    private final AiService ai;
    private final ShipmentRepository shipments;
    private final KnowledgeNoteRepository notes;
    private final TransactionTemplate tx;

    public AiIndexer(AiService ai, ShipmentRepository shipments, KnowledgeNoteRepository notes, PlatformTransactionManager tm) {
        this.ai = ai;
        this.shipments = shipments;
        this.notes = notes;
        this.tx = new TransactionTemplate(tm);
        this.tx.setReadOnly(true);
    }

    @Async
    @TransactionalEventListener
    public void onShipment(ShipmentChangedEvent e) {
        if (!ai.vectorAvailable()) return;
        if (e.deleted()) {
            ai.remove(e.shipmentId());
            return;
        }
        TenantContext.runAs(e.tenantId(), () -> tx.executeWithoutResult(st ->
                shipments.findById(e.shipmentId()).ifPresent(s -> indexShipment(e.tenantId(), s))));
    }

    @Async
    @TransactionalEventListener
    public void onNote(KnowledgeChangedEvent e) {
        if (!ai.vectorAvailable()) return;
        if (e.deleted()) {
            ai.remove(e.noteId());
            return;
        }
        TenantContext.runAs(e.tenantId(), () -> tx.executeWithoutResult(st ->
                notes.findById(e.noteId()).ifPresent(n -> indexNote(e.tenantId(), n))));
    }

    /** Reindicizza tutto il tenant corrente (pannello AI). */
    public int reindexAll(UUID tenantId) {
        int[] count = {0};
        TenantContext.runAs(tenantId, () -> tx.executeWithoutResult(st -> {
            shipments.findAll().forEach(s -> { indexShipment(tenantId, s); count[0]++; });
            notes.findAll().forEach(n -> { indexNote(tenantId, n); count[0]++; });
        }));
        return count[0];
    }

    private void indexShipment(UUID tenantId, Shipment s) {
        String text = Stream.of(
                        "Spedizione " + s.getReference(),
                        "Stato: " + ShipmentService.label(s.getStatus()),
                        s.getCarrier() == null ? null : "Corriere: " + s.getCarrier(),
                        s.getTrackingNumber() == null ? null : "Tracking: " + s.getTrackingNumber(),
                        s.getRecipientName() == null ? null : "Destinatario: " + s.getRecipientName(),
                        s.getRecipientCompany() == null ? null : "Azienda: " + s.getRecipientCompany(),
                        Stream.of(s.getAddress(), s.getZip(), s.getCity(), s.getProvince(), s.getCountry())
                                .filter(Objects::nonNull).collect(Collectors.joining(" ")),
                        s.getNotes(),
                        s.getCustom().isEmpty() ? null : s.getCustom().toString())
                .filter(x -> x != null && !x.isBlank())
                .collect(Collectors.joining("\n"));
        ai.index(tenantId, "shipment", s.getId(), s.getReference(), text);
    }

    private void indexNote(UUID tenantId, KnowledgeNote n) {
        ai.index(tenantId, "note", n.getId(), n.getTitle(),
                n.getTitle() + "\n" + String.join(", ", n.getTags()) + "\n" + n.getContent());
    }
}
