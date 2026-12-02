package it.lumontech.ctd.apipanel;

import com.fasterxml.jackson.databind.JsonNode;
import it.lumontech.ctd.calendar.CalendarDtos.EventInput;
import it.lumontech.ctd.calendar.CalendarDtos.EventView;
import it.lumontech.ctd.calendar.CalendarService;
import it.lumontech.ctd.channel.Channel;
import it.lumontech.ctd.channel.ChannelMapper;
import it.lumontech.ctd.channel.ChannelService;
import it.lumontech.ctd.common.BusinessException;
import it.lumontech.ctd.shipping.ShipmentDtos.PageResult;
import it.lumontech.ctd.shipping.ShipmentDtos.StatusInput;
import it.lumontech.ctd.shipping.ShipmentDtos.UpsertResult;
import it.lumontech.ctd.shipping.ShipmentService;
import it.lumontech.ctd.shipping.ShipmentStatus;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;

/**
 * API pubbliche per le integrazioni (autenticazione con chiave API, vedi pannello API e Canali).
 * Se la chiave è collegata a un canale PUSH, il JSON ricevuto viene convertito con la mappatura del canale.
 */
@RestController
@RequestMapping("/api/v1")
public class PublicApiController {

    private static final int MAX_BATCH = 500;

    private final ShipmentService shipments;
    private final ChannelService channels;
    private final CalendarService calendar;

    public PublicApiController(ShipmentService shipments, ChannelService channels, CalendarService calendar) {
        this.shipments = shipments;
        this.channels = channels;
        this.calendar = calendar;
    }

    private static ApiPrincipal principal() {
        return (ApiPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }

    private static String author() {
        return "API: " + principal().keyName();
    }

    // ---------- spedizioni ----------

    @GetMapping("/shipments")
    @PreAuthorize("hasAuthority('SCOPE_shipments:read')")
    public PageResult list(@RequestParam(required = false) List<ShipmentStatus> status,
                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant updatedSince,
                           @RequestParam(required = false) String q,
                           @RequestParam(defaultValue = "0") int page,
                           @RequestParam(defaultValue = "100") int size) {
        return shipments.page(new ShipmentService.Filter(q, status, null, updatedSince, "updatedAt", false, page, Math.min(size, 500)));
    }

    @GetMapping("/shipments/{reference}")
    @PreAuthorize("hasAuthority('SCOPE_shipments:read')")
    public Map<String, Object> get(@PathVariable String reference) {
        return shipments.getByReference(reference);
    }

    /** Crea o aggiorna (per ID esterno) una spedizione. */
    @PostMapping("/shipments")
    @PreAuthorize("hasAuthority('SCOPE_shipments:write')")
    public ResponseEntity<UpsertResult> upsert(@RequestBody JsonNode body) {
        if (!body.isObject()) throw new BusinessException("Il corpo deve essere un oggetto JSON");
        UpsertResult r = upsertOne(channel(), body);
        return ResponseEntity.status(r.created() ? 201 : 200).body(r);
    }

    /** Import massivo: array di oggetti (max 500). Restituisce l'esito per ciascun elemento. */
    @PostMapping("/shipments/batch")
    @PreAuthorize("hasAuthority('SCOPE_shipments:write')")
    public List<Map<String, Object>> batch(@RequestBody JsonNode body) {
        if (!body.isArray()) throw new BusinessException("Il corpo deve essere un array JSON");
        if (body.size() > MAX_BATCH) throw new BusinessException("Massimo " + MAX_BATCH + " elementi per chiamata");
        Channel channel = channel();
        List<Map<String, Object>> out = new ArrayList<>();
        int i = 0;
        for (JsonNode item : body) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("index", i++);
            try {
                UpsertResult u = upsertOne(channel, item);
                r.put("ok", true);
                r.put("reference", u.reference());
                r.put("created", u.created());
            } catch (Exception e) {
                r.put("ok", false);
                r.put("error", e.getMessage());
            }
            out.add(r);
        }
        return out;
    }

    @PatchMapping("/shipments/{reference}")
    @PreAuthorize("hasAuthority('SCOPE_shipments:write')")
    public Map<String, Object> patch(@PathVariable String reference, @RequestBody Map<String, Object> fields) {
        UUID id = (UUID) shipments.getByReference(reference).get("id");
        return shipments.patch(id, fields, author());
    }

    @PostMapping("/shipments/{reference}/status")
    @PreAuthorize("hasAuthority('SCOPE_shipments:write')")
    public Map<String, Object> status(@PathVariable String reference, @Valid @RequestBody StatusInput in) {
        UUID id = (UUID) shipments.getByReference(reference).get("id");
        return shipments.changeStatus(id, in, author());
    }

    // ---------- calendario ----------

    @GetMapping("/calendar/events")
    @PreAuthorize("hasAuthority('SCOPE_calendar:read')")
    public List<EventView> events(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return calendar.list(apiActor(), from, to);
    }

    @PostMapping("/calendar/events")
    @PreAuthorize("hasAuthority('SCOPE_calendar:write')")
    public ResponseEntity<EventView> createEvent(@Valid @RequestBody EventInput in) {
        return ResponseEntity.status(201).body(calendar.create(apiActor(), in));
    }

    private CalendarService.Actor apiActor() {
        // le integrazioni vedono solo gli eventi condivisi e organizzano a nome della chiave
        return new CalendarService.Actor(null, "API: " + principal().keyName(), "noreply@ctd.local", null);
    }

    private Channel channel() {
        UUID id = principal().channelId();
        return id == null ? null : channels.find(id).filter(Channel::isActive)
                .orElseThrow(() -> new BusinessException("Il canale collegato alla chiave è disattivato"));
    }

    private UpsertResult upsertOne(Channel channel, JsonNode item) {
        if (channel != null) {
            ChannelMapper.Mapped m = ChannelMapper.map(item, channel.getFieldMapping(), channel.getConfig().externalIdPath);
            return shipments.upsertExternal(channel, m.externalId(), m.fields(), "Canale " + channel.getName());
        }
        ChannelMapper.Mapped m = ChannelMapper.map(item, Map.of(), null);
        return shipments.upsertExternal(null, m.externalId(), m.fields(), author());
    }
}
