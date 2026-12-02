package it.lumontech.ctd.channel;

import com.fasterxml.jackson.core.JsonPointer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import it.lumontech.ctd.common.BusinessException;

import java.util.*;

/**
 * Converte un elemento JSON ricevuto da un canale nei campi della spedizione.
 * La mappatura è {campo spedizione → JSON Pointer}; senza mappatura si usano i campi di primo livello con lo stesso nome.
 */
public final class ChannelMapper {

    private ChannelMapper() {}

    public record Mapped(String externalId, Map<String, Object> fields) {}

    public static Mapped map(JsonNode item, Map<String, String> mapping, String externalIdPath) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (mapping == null || mapping.isEmpty()) {
            item.properties().forEach(e -> {
                Object v = scalar(e.getValue());
                if (v != null || e.getValue().isNull()) out.put(e.getKey(), v);
            });
        } else {
            mapping.forEach((field, path) -> {
                if (path == null || path.isBlank()) return;
                JsonNode n = item.at(pointer(path));
                if (!n.isMissingNode()) out.put(field, scalar(n));
            });
        }
        String extPath = externalIdPath == null || externalIdPath.isBlank() ? "/externalId" : externalIdPath;
        JsonNode ext = item.at(pointer(extPath));
        if (ext.isMissingNode() && (externalIdPath == null || externalIdPath.isBlank())) ext = item.at("/id");
        String externalId = ext.isMissingNode() || ext.isNull() ? null : ext.asText();
        out.remove("externalId");
        return new Mapped(externalId, out);
    }

    /** Estrae la lista di elementi dalla risposta (array, oppure singolo oggetto). */
    public static List<JsonNode> items(JsonNode root, String itemsPath) {
        JsonNode node = itemsPath == null || itemsPath.isBlank() ? root : root.at(pointer(itemsPath));
        if (node.isMissingNode()) throw new BusinessException("Percorso elementi '" + itemsPath + "' non trovato nella risposta");
        List<JsonNode> list = new ArrayList<>();
        if (node instanceof ArrayNode arr) arr.forEach(list::add);
        else if (node.isObject()) list.add(node);
        else throw new BusinessException("La risposta non contiene un elenco di elementi");
        return list;
    }

    static JsonPointer pointer(String path) {
        String p = path.trim();
        if (!p.startsWith("/")) p = "/" + p.replace('.', '/');
        try {
            return JsonPointer.compile(p);
        } catch (IllegalArgumentException e) {
            throw new BusinessException("Percorso JSON non valido: " + path);
        }
    }

    private static Object scalar(JsonNode n) {
        if (n == null || n.isNull() || n.isMissingNode()) return null;
        if (n.isBoolean()) return n.booleanValue();
        if (n.isNumber()) return n.decimalValue();
        if (n.isValueNode()) return n.asText();
        return null; // oggetti/array annidati vanno mappati esplicitamente
    }
}
