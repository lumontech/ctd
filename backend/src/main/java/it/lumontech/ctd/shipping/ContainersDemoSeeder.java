package it.lumontech.ctd.shipping;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import it.lumontech.ctd.common.AppProperties;
import it.lumontech.ctd.shipping.GridLayout.ColumnState;
import it.lumontech.ctd.shipping.ShipmentDtos.ColumnDef;
import it.lumontech.ctd.shipping.ShipmentDtos.CustomColumnInput;
import it.lumontech.ctd.tenant.TenantContext;
import it.lumontech.ctd.tenant.TenantRepository;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Dati iniziali delle spedizioni: l'"Elenco containers in arrivo" di CTD (colonne + righe).
 * Viene caricato solo se il tenant iniziale non ha ancora spedizioni né colonne personalizzate,
 * quindi non tocca mai dati inseriti dagli utenti. Disattivabile con app.demo.containers=false.
 */
@Component
@Order(20)
public class ContainersDemoSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ContainersDemoSeeder.class);
    private static final String RESOURCE = "demo/containers-in-arrivo.json";

    record Col(String key, String label, ColumnType type, List<String> options) {}
    record Data(List<Col> colonne, List<String> layout, Map<String, Integer> larghezze, List<Map<String, Object>> righe) {}

    private final TenantRepository tenants;
    private final ShipmentService service;
    private final ShipmentRepository shipments;
    private final ShipmentColumnRepository columns;
    private final AppProperties props;
    private final ObjectMapper mapper;
    private final boolean enabled;

    public ContainersDemoSeeder(TenantRepository tenants, ShipmentService service, ShipmentRepository shipments,
                                ShipmentColumnRepository columns, AppProperties props, ObjectMapper mapper,
                                @Value("${app.demo.containers:true}") boolean enabled) {
        this.tenants = tenants;
        this.service = service;
        this.shipments = shipments;
        this.columns = columns;
        this.props = props;
        this.mapper = mapper;
        this.enabled = enabled;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) return;
        tenants.findByCode(props.bootstrap().tenantCode()).ifPresent(t -> TenantContext.runAs(t.getId(), () -> {
            try {
                seed();
            } catch (Exception e) {
                log.warn("Dati iniziali spedizioni non caricati: {}", e.getMessage());
            }
        }));
    }

    void seed() throws Exception {
        if (shipments.count() > 0 || !columns.findAllByOrderByCreatedAtAsc().isEmpty()) return;
        Data data;
        try (InputStream in = new ClassPathResource(RESOURCE).getInputStream()) {
            data = mapper.readValue(in, new TypeReference<>() {});
        }
        // colonne personalizzate: chiave logica del file -> chiave reale (cf_...)
        Map<String, String> keys = new HashMap<>();
        for (Col c : data.colonne()) {
            ColumnDef d = service.addColumn(new CustomColumnInput(c.label(), c.type(), c.options()));
            keys.put(c.key(), d.key());
        }
        // layout: prima le colonne del foglio, poi le altre nascoste (riattivabili da "Colonne")
        List<ColumnState> layout = new ArrayList<>();
        Set<String> shown = new HashSet<>();
        for (String k : data.layout()) {
            String real = keys.getOrDefault(k, k);
            Integer w = data.larghezze() == null ? null : data.larghezze().get(k);
            layout.add(new ColumnState(real, w, false));
            shown.add(real);
        }
        for (ColumnDef d : service.columns()) {
            if (!shown.contains(d.key())) layout.add(new ColumnState(d.key(), null, true));
        }
        service.saveLayout(layout);

        for (Map<String, Object> row : data.righe()) {
            Map<String, Object> fields = new LinkedHashMap<>();
            row.forEach((k, v) -> fields.put(keys.getOrDefault(k, k), v));
            service.create(fields, "Importazione foglio container", null);
        }
        log.info("Spedizioni iniziali: {} container importati con {} colonne", data.righe().size(), keys.size());
    }
}
