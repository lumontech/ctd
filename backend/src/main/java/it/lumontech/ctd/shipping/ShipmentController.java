package it.lumontech.ctd.shipping;

import it.lumontech.ctd.security.CurrentUser;
import it.lumontech.ctd.shipping.GridLayout.ColumnState;
import it.lumontech.ctd.shipping.ShipmentDtos.*;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/shipments")
@PreAuthorize("hasRole('VIEWER')")
public class ShipmentController {

    private final ShipmentService service;

    public ShipmentController(ShipmentService service) {
        this.service = service;
    }

    private static String author() {
        return CurrentUser.get().fullName();
    }

    @GetMapping("/columns")
    public List<ColumnDef> columns() {
        return service.columns();
    }

    @PutMapping("/columns/layout")
    @PreAuthorize("hasRole('ADMIN')")
    public List<ColumnDef> layout(@RequestBody List<ColumnState> states) {
        return service.saveLayout(states);
    }

    @PostMapping("/columns")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ColumnDef addColumn(@Valid @RequestBody CustomColumnInput in) {
        return service.addColumn(in);
    }

    @PutMapping("/columns/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateColumn(@PathVariable UUID id, @Valid @RequestBody CustomColumnInput in) {
        service.updateColumn(id, in);
    }

    @DeleteMapping("/columns/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteColumn(@PathVariable UUID id) {
        service.deleteColumn(id);
    }

    @GetMapping
    public PageResult list(@RequestParam(required = false) String q,
                           @RequestParam(required = false) List<ShipmentStatus> status,
                           @RequestParam(required = false) UUID channelId,
                           @RequestParam(required = false) String sort,
                           @RequestParam(defaultValue = "true") boolean desc,
                           @RequestParam(defaultValue = "0") int page,
                           @RequestParam(defaultValue = "100") int size) {
        return service.page(new ShipmentService.Filter(q, status, channelId, null, sort, desc, page, size));
    }

    @GetMapping("/stats")
    public Stats stats() {
        return service.stats();
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping
    @PreAuthorize("hasRole('MEMBER')")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@RequestBody(required = false) Map<String, Object> fields) {
        return service.create(fields == null ? Map.of() : fields, author(), null);
    }

    /** Modifica di una o più celle: corpo {"campo": valore, ...}. */
    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('MEMBER')")
    public Map<String, Object> patch(@PathVariable UUID id, @RequestBody Map<String, Object> fields) {
        return service.patch(id, fields, author());
    }

    @PostMapping("/bulk-update")
    @PreAuthorize("hasRole('MEMBER')")
    public Map<String, Integer> bulkUpdate(@Valid @RequestBody BulkUpdate in) {
        return Map.of("updated", service.bulkPatch(in.ids(), in.fields(), author()));
    }

    @PostMapping("/{id}/status")
    @PreAuthorize("hasRole('MEMBER')")
    public Map<String, Object> status(@PathVariable UUID id, @Valid @RequestBody StatusInput in) {
        return service.changeStatus(id, in, author());
    }

    @GetMapping("/{id}/events")
    public List<EventView> events(@PathVariable UUID id) {
        return service.history(id);
    }

    @PostMapping("/bulk-delete")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Integer> delete(@Valid @RequestBody BulkIds in) {
        return Map.of("deleted", service.delete(in.ids()));
    }

    /** Esporta in CSV (separatore ';', compatibile con Excel italiano) le righe filtrate e le colonne visibili. */
    @GetMapping(value = "/export.csv")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String q,
                                         @RequestParam(required = false) List<ShipmentStatus> status,
                                         @RequestParam(required = false) UUID channelId) {
        List<ColumnDef> cols = service.columns().stream().filter(c -> !c.hidden()).toList();
        StringBuilder sb = new StringBuilder("﻿");
        sb.append(String.join(";", cols.stream().map(c -> csv(c.label())).toList())).append("\r\n");
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("Europe/Rome"));
        int page = 0;
        PageResult result;
        do {
            result = service.page(new ShipmentService.Filter(q, status, channelId, null, "createdAt", false, page++, 500));
            for (Map<String, Object> row : result.rows()) {
                sb.append(String.join(";", cols.stream().map(c -> {
                    Object v = row.get(c.key());
                    if (v instanceof Instant i) return csv(fmt.format(i));
                    return csv(v == null ? "" : v.toString());
                }).toList())).append("\r\n");
            }
        } while ((long) page * 500 < result.total() && page < 200);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"spedizioni.csv\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    static String csv(String v) {
        String s = v;
        // evita l'interpretazione come formula in Excel
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }
}
