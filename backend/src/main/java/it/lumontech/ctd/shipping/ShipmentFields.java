package it.lumontech.ctd.shipping;

import it.lumontech.ctd.common.BusinessException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Definizione delle colonne fisse della griglia e conversione dei valori in ingresso
 * (modifica manuale di una cella, API pubbliche, import dai canali).
 */
public final class ShipmentFields {

    private ShipmentFields() {}

    public record BuiltIn(String key, String label, ColumnType type, boolean editable, int width, List<String> options,
                          String sortAttribute, Function<Shipment, Object> getter, BiConsumer<Shipment, Object> setter) {}

    private static final List<String> STATUSES = Arrays.stream(ShipmentStatus.values()).map(Enum::name).toList();

    public static final List<BuiltIn> BUILT_IN = List.of(
            ro("reference", "Riferimento", ColumnType.TEXT, 130, "reference", Shipment::getReference),
            new BuiltIn("status", "Stato", ColumnType.SELECT, true, 150, STATUSES, "status",
                    s -> s.getStatus().name(), (s, v) -> s.setStatus(status(v))),
            ro("channel", "Canale", ColumnType.TEXT, 140, null, s -> s.getChannel() == null ? null : s.getChannel().getName()),
            text("externalId", "ID esterno", 140, Shipment::getExternalId, Shipment::setExternalId, 200),
            text("carrier", "Corriere", 120, Shipment::getCarrier, Shipment::setCarrier, 100),
            text("trackingNumber", "Tracking", 160, Shipment::getTrackingNumber, Shipment::setTrackingNumber, 100),
            new BuiltIn("trackingUrl", "Link tracking", ColumnType.URL, true, 160, List.of(), null,
                    Shipment::getTrackingUrl, (s, v) -> s.setTrackingUrl(str(v, 500))),
            text("recipientName", "Destinatario", 180, Shipment::getRecipientName, Shipment::setRecipientName, 200),
            text("recipientCompany", "Azienda", 160, Shipment::getRecipientCompany, Shipment::setRecipientCompany, 200),
            text("address", "Indirizzo", 220, Shipment::getAddress, Shipment::setAddress, 300),
            text("city", "Città", 130, Shipment::getCity, Shipment::setCity, 120),
            text("zip", "CAP", 80, Shipment::getZip, Shipment::setZip, 20),
            new BuiltIn("province", "Prov.", ColumnType.TEXT, true, 70, List.of(), "province",
                    Shipment::getProvince, (s, v) -> s.setProvince(upper(str(v, 10)))),
            new BuiltIn("country", "Nazione", ColumnType.TEXT, true, 80, List.of(), "country",
                    Shipment::getCountry, (s, v) -> s.setCountry(country(v))),
            new BuiltIn("email", "Email", ColumnType.EMAIL, true, 190, List.of(), "email",
                    Shipment::getEmail, (s, v) -> s.setEmail(email(v))),
            new BuiltIn("phone", "Telefono", ColumnType.PHONE, true, 130, List.of(), null,
                    Shipment::getPhone, (s, v) -> s.setPhone(str(v, 50))),
            new BuiltIn("packages", "Colli", ColumnType.NUMBER, true, 70, List.of(), "packages",
                    Shipment::getPackages, (s, v) -> s.setPackages(integer(v))),
            new BuiltIn("weightKg", "Peso (kg)", ColumnType.NUMBER, true, 90, List.of(), "weightKg",
                    Shipment::getWeightKg, (s, v) -> s.setWeightKg(decimal(v))),
            new BuiltIn("codAmount", "Contrassegno", ColumnType.CURRENCY, true, 110, List.of(), "codAmount",
                    Shipment::getCodAmount, (s, v) -> s.setCodAmount(decimal(v))),
            new BuiltIn("shipDate", "Data spedizione", ColumnType.DATE, true, 120, List.of(), "shipDate",
                    s -> s.getShipDate() == null ? null : s.getShipDate().toString(), (s, v) -> s.setShipDate(date(v))),
            new BuiltIn("deliveredAt", "Consegnata il", ColumnType.DATETIME, true, 150, List.of(), "deliveredAt",
                    Shipment::getDeliveredAt, (s, v) -> s.setDeliveredAt(instant(v))),
            new BuiltIn("notifyRecipient", "Avvisa destinatario", ColumnType.CHECKBOX, true, 90, List.of(), null,
                    Shipment::isNotifyRecipient, (s, v) -> s.setNotifyRecipient(bool(v))),
            new BuiltIn("notes", "Note", ColumnType.LONGTEXT, true, 220, List.of(), null,
                    Shipment::getNotes, (s, v) -> s.setNotes(str(v, 10_000))),
            ro("createdBy", "Creato da", ColumnType.TEXT, 140, null, Shipment::getCreatedBy),
            ro("createdAt", "Creato il", ColumnType.DATETIME, 150, "createdAt", Shipment::getCreatedAt),
            ro("updatedAt", "Modificato il", ColumnType.DATETIME, 150, "updatedAt", Shipment::getUpdatedAt));

    private static final Map<String, BuiltIn> BY_KEY = new LinkedHashMap<>();

    static {
        BUILT_IN.forEach(b -> BY_KEY.put(b.key(), b));
    }

    public static Optional<BuiltIn> builtIn(String key) {
        return Optional.ofNullable(BY_KEY.get(key));
    }

    /** Valori di una riga per la griglia e per le API. */
    public static Map<String, Object> row(Shipment s, List<ShipmentColumn> customs) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", s.getId());
        row.put("version", s.getVersion());
        for (BuiltIn b : BUILT_IN) {
            row.put(b.key(), b.getter().apply(s));
        }
        for (ShipmentColumn c : customs) {
            row.put(c.getKey(), s.getCustom().get(c.getKey()));
        }
        return row;
    }

    /** Applica un singolo campo; le chiavi sconosciute o non modificabili generano errore. */
    public static void apply(Shipment s, String key, Object value, Map<String, ShipmentColumn> customs) {
        BuiltIn b = BY_KEY.get(key);
        try {
            if (b != null) {
                if (!b.editable()) throw new BusinessException("Il campo '" + key + "' non è modificabile");
                b.setter().accept(s, value);
                return;
            }
            ShipmentColumn c = customs.get(key);
            if (c == null) throw new BusinessException("Colonna sconosciuta: " + key);
            Object converted = convertCustom(c, value);
            if (converted == null) s.getCustom().remove(key);
            else s.getCustom().put(key, converted);
        } catch (BusinessException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new BusinessException("Valore non valido per '" + key + "': " + value);
        }
    }

    static Object convertCustom(ShipmentColumn c, Object v) {
        if (v == null || (v instanceof String str && str.isBlank())) return null;
        return switch (c.getType()) {
            case NUMBER, CURRENCY -> decimal(v);
            case DATE -> date(v).toString();
            case DATETIME -> instant(v).toString();
            case CHECKBOX -> bool(v);
            case EMAIL -> email(v);
            case SELECT -> {
                String s = v.toString().trim();
                if (!c.getOptions().isEmpty() && !c.getOptions().contains(s)) {
                    throw new BusinessException("Valore '" + s + "' non previsto per " + c.getLabel());
                }
                yield s;
            }
            default -> str(v, 10_000);
        };
    }

    // ---- conversioni ----

    private static BuiltIn ro(String key, String label, ColumnType type, int width, String sort, Function<Shipment, Object> getter) {
        return new BuiltIn(key, label, type, false, width, List.of(), sort, getter, (s, v) -> {});
    }

    private static BuiltIn text(String key, String label, int width, Function<Shipment, String> getter,
                                BiConsumer<Shipment, String> setter, int max) {
        return new BuiltIn(key, label, ColumnType.TEXT, true, width, List.of(), key, getter::apply,
                (s, v) -> setter.accept(s, str(v, max)));
    }

    static String str(Object v, int max) {
        if (v == null) return null;
        String s = v.toString().trim();
        if (s.isEmpty()) return null;
        if (s.length() > max) throw new BusinessException("Testo troppo lungo (max " + max + ")");
        return s;
    }

    static String upper(String s) {
        return s == null ? null : s.toUpperCase(Locale.ROOT);
    }

    static String country(Object v) {
        String s = upper(str(v, 2));
        if (s != null && !s.matches("[A-Z]{2}")) throw new BusinessException("Nazione: usare il codice ISO a 2 lettere (es. IT)");
        return s;
    }

    static String email(Object v) {
        String s = str(v, 254);
        if (s != null && !s.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) throw new BusinessException("Email non valida: " + s);
        return s == null ? null : s.toLowerCase(Locale.ROOT);
    }

    static ShipmentStatus status(Object v) {
        String s = str(v, 30);
        if (s == null) throw new BusinessException("Lo stato è obbligatorio");
        try {
            return ShipmentStatus.valueOf(s.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BusinessException("Stato non valido: " + s);
        }
    }

    static Integer integer(Object v) {
        BigDecimal d = decimal(v);
        return d == null ? null : d.intValueExact();
    }

    static BigDecimal decimal(Object v) {
        if (v == null) return null;
        if (v instanceof Number n) return new BigDecimal(n.toString());
        String s = v.toString().trim();
        if (s.isEmpty()) return null;
        // accetta sia "1.234,56" sia "1234.56"
        if (s.contains(",")) s = s.replace(".", "").replace(",", ".");
        return new BigDecimal(s);
    }

    static Boolean bool(Object v) {
        if (v == null) return false;
        if (v instanceof Boolean b) return b;
        String s = v.toString().trim().toLowerCase(Locale.ROOT);
        return s.equals("true") || s.equals("1") || s.equals("si") || s.equals("sì") || s.equals("yes") || s.equals("x");
    }

    static LocalDate date(Object v) {
        String s = str(v, 40);
        if (s == null) return null;
        if (s.matches("\\d{2}/\\d{2}/\\d{4}")) return LocalDate.parse(s, DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        if (s.length() > 10) return OffsetDateTime.parse(s).toLocalDate();
        return LocalDate.parse(s);
    }

    static Instant instant(Object v) {
        String s = str(v, 40);
        if (s == null) return null;
        if (s.length() == 10) return LocalDate.parse(s).atStartOfDay(java.time.ZoneId.of("Europe/Rome")).toInstant();
        return OffsetDateTime.parse(s).toInstant();
    }
}
