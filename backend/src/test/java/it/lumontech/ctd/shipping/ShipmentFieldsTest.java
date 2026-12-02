package it.lumontech.ctd.shipping;

import it.lumontech.ctd.common.BusinessException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ShipmentFieldsTest {

    private final Map<String, ShipmentColumn> customs = Map.of(
            "cf_tessuto", new ShipmentColumn("cf_tessuto", "Tessuto", ColumnType.SELECT, List.of("Denim", "Velluto")),
            "cf_metri", new ShipmentColumn("cf_metri", "Metri", ColumnType.NUMBER, List.of()));

    @Test
    void convertsItalianNumbersDatesAndStatus() {
        Shipment s = new Shipment("SP1");
        ShipmentFields.apply(s, "weightKg", "1.234,5", customs);
        ShipmentFields.apply(s, "shipDate", "03/12/2026", customs);
        ShipmentFields.apply(s, "status", "in_transit", customs);
        ShipmentFields.apply(s, "province", "na", customs);
        assertThat(s.getWeightKg()).isEqualByComparingTo(new BigDecimal("1234.5"));
        assertThat(s.getShipDate()).isEqualTo(LocalDate.of(2026, 12, 3));
        assertThat(s.getStatus()).isEqualTo(ShipmentStatus.IN_TRANSIT);
        assertThat(s.getProvince()).isEqualTo("NA");
    }

    @Test
    void customColumnsAreValidated() {
        Shipment s = new Shipment("SP1");
        ShipmentFields.apply(s, "cf_tessuto", "Velluto", customs);
        ShipmentFields.apply(s, "cf_metri", "12,5", customs);
        assertThat(s.getCustom()).containsEntry("cf_tessuto", "Velluto").containsEntry("cf_metri", new BigDecimal("12.5"));
        assertThatThrownBy(() -> ShipmentFields.apply(s, "cf_tessuto", "Lana", customs)).isInstanceOf(BusinessException.class);
        ShipmentFields.apply(s, "cf_tessuto", "", customs);
        assertThat(s.getCustom()).doesNotContainKey("cf_tessuto");
    }

    @Test
    void rejectsReadOnlyUnknownAndInvalidValues() {
        Shipment s = new Shipment("SP1");
        assertThatThrownBy(() -> ShipmentFields.apply(s, "reference", "X", customs)).hasMessageContaining("non è modificabile");
        assertThatThrownBy(() -> ShipmentFields.apply(s, "boh", "X", customs)).hasMessageContaining("sconosciuta");
        assertThatThrownBy(() -> ShipmentFields.apply(s, "email", "non-una-mail", customs)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> ShipmentFields.apply(s, "country", "Italia", customs)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> ShipmentFields.apply(s, "packages", "abc", customs)).isInstanceOf(BusinessException.class);
    }

    @Test
    void slugBuildsSafeKeys() {
        assertThat(ShipmentService.slug("Città di consegna!")).isEqualTo("citta_di_consegna");
        assertThat(ShipmentService.slug("***")).isEqualTo("campo");
    }
}
