package com.ebim.tms.integration.connector.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ebim.tms.shared.api.InvalidRequestException;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The three mappers against real-shaped payloads (ADR-038): a Shopify Admin API order, a WooCommerce
 * REST v3 order and the Odoo delivery document the poller assembles. They translate names and units
 * only; every decision is the intake's.
 */
class ConnectorMappersTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    static JsonNode fixture(String name) {
        try (InputStream in = ConnectorMappersTest.class.getResourceAsStream("/connectors/" + name)) {
            return JSON.readTree(in);
        } catch (IOException missing) {
            throw new IllegalStateException(missing);
        }
    }

    @Nested
    class Shopify {

        @Test
        @DisplayName("identity, status, recipient, address with coordinates, phone, delivery date and shippable lines")
        void mapsAnOrder() {
            ConnectorOrder order = ShopifyOrderMapper.map("orders/create", fixture("shopify-order.json"));

            assertThat(order.externalId()).isEqualTo("5813249876123");
            assertThat(order.externalNumber()).isEqualTo("#1001");
            assertThat(order.cancelled()).isFalse();
            assertThat(order.status()).isEqualTo("paid");
            assertThat(order.createdAt()).isEqualTo(OffsetDateTime.parse("2026-11-28T10:15:30-05:00"));
            assertThat(order.updatedAt()).isEqualTo(OffsetDateTime.parse("2026-11-28T10:15:32-05:00"));
            assertThat(order.requestedDate()).isEqualTo(LocalDate.of(2026, 12, 2));
            assertThat(order.customerName()).isEqualTo("María Quispe");
            assertThat(order.phone()).isEqualTo("+51 987 654 321");
            assertThat(order.email()).isEqualTo("maria.quispe@example.com");
            assertThat(order.totalWeightKg()).isEqualByComparingTo("5.4");

            ConnectorOrder.Address address = order.shipTo();
            assertThat(address.address1()).isEqualTo("Av. José Larco 1232");
            assertThat(address.address2()).isEqualTo("Dpto 502");
            assertThat(address.city()).isEqualTo("Miraflores");
            assertThat(address.province()).isEqualTo("Lima");
            assertThat(address.zip()).isEqualTo("15074");
            assertThat(address.countryCode()).isEqualTo("PE");
            assertThat(address.latitude()).isEqualByComparingTo("-12.1255");
            assertThat(address.longitude()).isEqualByComparingTo("-77.0297");

            // The gift card does not require shipping and is dropped; a line without SKU gets the variant.
            assertThat(order.lines()).hasSize(2);
            assertThat(order.lines().get(0).sku()).isEqualTo("CAFE-CH-1KG-M");
            assertThat(order.lines().get(0).description()).isEqualTo("Café de Chanchamayo 1kg - Molido");
            assertThat(order.lines().get(0).quantity()).isEqualByComparingTo("2");
            assertThat(order.lines().get(0).unitWeightKg()).isEqualByComparingTo("1.5");
            assertThat(order.lines().get(1).sku()).isEqualTo("SHOPIFY-45123456789013");
            assertThat(order.lines().get(1).unitWeightKg()).isEqualByComparingTo("2.4");
        }

        @Test
        @DisplayName("the cancel topic and a cancelled_at are cancellations")
        void cancellation() {
            assertThat(ShopifyOrderMapper.map("orders/cancelled", fixture("shopify-order.json")).cancelled()).isTrue();
            ObjectNode cancelled = (ObjectNode) fixture("shopify-order.json");
            cancelled.put("cancelled_at", "2026-11-28T11:00:00-05:00");
            assertThat(ShopifyOrderMapper.map("orders/updated", cancelled).cancelled()).isTrue();
        }

        @Test
        @DisplayName("an order without an id is refused")
        void noId() {
            assertThatThrownBy(() -> ShopifyOrderMapper.map("orders/create", JSON.readTree("{\"name\":\"#9\"}")))
                    .isInstanceOf(InvalidRequestException.class);
        }
    }

    @Nested
    class WooCommerce {

        @Test
        @DisplayName("shipping address with company, UTC timestamps from *_gmt, delivery-date meta and SKU fallback")
        void mapsAnOrder() {
            ConnectorOrder order = WooCommerceOrderMapper.map("order.created", fixture("woocommerce-order.json"));

            assertThat(order.externalId()).isEqualTo("727");
            assertThat(order.externalNumber()).isEqualTo("727");
            assertThat(order.status()).isEqualTo("processing");
            assertThat(order.cancelled()).isFalse();
            assertThat(order.createdAt()).isEqualTo(OffsetDateTime.parse("2026-11-28T14:40:12Z"));
            assertThat(order.updatedAt()).isEqualTo(OffsetDateTime.parse("2026-11-28T14:41:03Z"));
            assertThat(order.requestedDate()).isEqualTo(LocalDate.of(2026, 12, 3));
            assertThat(order.customerName()).isEqualTo("Carlos Andrade");
            assertThat(order.phone()).isEqualTo("+593 99 123 4567");
            assertThat(order.email()).isEqualTo("carlos.andrade@example.com");
            assertThat(order.shipTo().name()).isEqualTo("Ferretería Andrade");
            assertThat(order.shipTo().countryCode()).isEqualTo("EC");
            assertThat(order.shipTo().province()).isEqualTo("G");
            assertThat(order.shipTo().latitude()).isNull();
            assertThat(order.lines()).extracting(ConnectorOrder.Line::sku).containsExactly("TAL-650", "WOO-22-23");
            assertThat(order.lines().get(1).quantity()).isEqualByComparingTo("3");
            assertThat(order.lines().get(1).unitWeightKg()).isNull();
        }

        @Test
        @DisplayName("order.deleted carries only the id and is a cancellation")
        void deleted() {
            ConnectorOrder order = WooCommerceOrderMapper.map("order.deleted", JSON.readTree("{\"id\":727}"));
            assertThat(order.cancelled()).isTrue();
            assertThat(order.externalId()).isEqualTo("727");
        }

        @Test
        @DisplayName("without a shipping address the billing address is the destination")
        void billingFallback() {
            ObjectNode order = (ObjectNode) fixture("woocommerce-order.json");
            order.set("shipping", JSON.readTree("{\"first_name\":\"\",\"address_1\":\"\",\"city\":\"\",\"country\":\"\"}"));
            ConnectorOrder mapped = WooCommerceOrderMapper.map("order.updated", order);
            assertThat(mapped.shipTo().address1()).isEqualTo("Av. 9 de Octubre 1200");
            assertThat(mapped.phone()).isEqualTo("0991234567");
        }
    }

    @Nested
    class Odoo {

        @Test
        @DisplayName("picking, partner (Odoo's false and 0.0 read as absent), moves with product codes, weights and UoM")
        void mapsADelivery() {
            ConnectorOrder order = OdooPickingMapper.map(fixture("odoo-picking.json"), ZoneId.of("America/Lima"));

            assertThat(order.externalId()).isEqualTo("412");
            assertThat(order.externalNumber()).isEqualTo("WH/OUT/00412 (S00087)");
            assertThat(order.status()).isEqualTo("assigned");
            assertThat(order.updatedAt()).isEqualTo(OffsetDateTime.parse("2026-11-28T15:05:47Z"));
            // scheduled_date 13:00 UTC is 08:00 in Lima, the same day.
            assertThat(order.requestedDate()).isEqualTo(LocalDate.of(2026, 12, 1));
            assertThat(order.customerName()).isEqualTo("Almacén Ate");
            assertThat(order.phone()).isEqualTo("+51 912 345 678");
            assertThat(order.shipTo().name()).isEqualTo("Distribuidora Andina SAC - Almacén Ate");
            assertThat(order.shipTo().address2()).isNull();
            assertThat(order.shipTo().province()).isEqualTo("Lima (PE)");
            assertThat(order.shipTo().countryCode()).isEqualTo("PE");
            assertThat(order.shipTo().latitude()).as("0.0 is not a position").isNull();

            assertThat(order.lines()).hasSize(2);
            assertThat(order.lines().get(0).sku()).isEqualTo("ACE-5L");
            assertThat(order.lines().get(0).uom()).isEqualTo("UN");
            assertThat(order.lines().get(0).unitWeightKg()).isEqualByComparingTo("4.6");
            assertThat(order.lines().get(0).unitVolumeM3()).isEqualByComparingTo("0.0062");
            assertThat(order.lines().get(1).sku()).isEqualTo("ODOO-81");
            assertThat(order.lines().get(1).uom()).isEqualTo("BOLSA");
            assertThat(order.lines().get(1).quantity()).isEqualByComparingTo(BigDecimal.TEN);
            assertThat(order.lines().get(1).unitVolumeM3()).isNull();
        }
    }
}
