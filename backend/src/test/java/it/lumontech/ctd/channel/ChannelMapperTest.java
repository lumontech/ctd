package it.lumontech.ctd.channel;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChannelMapperTest {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void mapsNestedFieldsWithJsonPointers() throws Exception {
        JsonNode item = json.readTree("""
                {"order":{"id":"A-1"},"customer":{"name":"Luca","address":{"city":"Nola"}},"weight":2.5}""");
        var m = ChannelMapper.map(item,
                Map.of("recipientName", "/customer/name", "city", "customer.address.city", "weightKg", "/weight"),
                "/order/id");
        assertThat(m.externalId()).isEqualTo("A-1");
        assertThat(m.fields()).containsEntry("recipientName", "Luca").containsEntry("city", "Nola")
                .containsEntry("weightKg", new BigDecimal("2.5"));
    }

    @Test
    void withoutMappingUsesTopLevelFieldsAndIdFallback() throws Exception {
        JsonNode item = json.readTree("{\"id\":7,\"city\":\"Napoli\",\"nested\":{\"x\":1}}");
        var m = ChannelMapper.map(item, Map.of(), null);
        assertThat(m.externalId()).isEqualTo("7");
        assertThat(m.fields()).containsEntry("city", "Napoli").doesNotContainKey("nested");
    }

    @Test
    void extractsItemsArray() throws Exception {
        JsonNode root = json.readTree("{\"data\":{\"items\":[{\"a\":1},{\"a\":2}]}}");
        assertThat(ChannelMapper.items(root, "/data/items")).hasSize(2);
        assertThat(ChannelMapper.items(json.readTree("{\"a\":1}"), null)).hasSize(1);
        assertThatThrownBy(() -> ChannelMapper.items(root, "/manca")).hasMessageContaining("non trovato");
    }
}
