package com.ebim.tms.integration.application.connector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ebim.tms.integration.domain.connector.OrderConnectorType;
import com.ebim.tms.integration.domain.connector.SapB1Document;
import com.ebim.tms.shared.api.InvalidRequestException;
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
 * The V92 mappers against real-shaped payloads (ADR-038 addendum): a Jumpseller webhook order, a Tiendanube
 * REST order and a SAP Business One Service Layer page with its business partner. They translate names and
 * units only; every decision is the intake's.
 */
class ConnectorMappersIITest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    private static JsonNode fixture(String name) {
        return ConnectorMappersTest.fixture(name);
    }

    @Nested
    class Jumpseller {

        @Test
        @DisplayName("identity, normalised status, comuna as city, coordinates, phone, delivery date field and lines")
        void mapsAnOrder() {
            ConnectorOrder order = JumpsellerOrderMapper.map("order_created", fixture("jumpseller-order.json"));

            assertThat(order.externalId()).isEqualTo("10423");
            assertThat(order.externalNumber()).isEqualTo("#10423");
            assertThat(order.cancelled()).isFalse();
            assertThat(order.status()).isEqualTo("paid");
            assertThat(order.createdAt()).isEqualTo(OffsetDateTime.parse("2026-11-28T15:15:30Z"));
            assertThat(order.updatedAt()).isEqualTo(OffsetDateTime.parse("2026-11-28T15:20:02Z"));
            assertThat(order.requestedDate()).isEqualTo(LocalDate.of(2026, 12, 2));
            assertThat(order.customerName()).isEqualTo("Camila Rojas");
            assertThat(order.phone()).isEqualTo("+56 9 8765 4321");
            assertThat(order.email()).isEqualTo("camila.rojas@example.com");
            assertThat(order.note()).isEqualTo("Dejar en conserjería");

            ConnectorOrder.Address address = order.shipTo();
            assertThat(address.address1()).isEqualTo("Av. Apoquindo 4501");
            assertThat(address.address2()).isEqualTo("Depto 1203");
            assertThat(address.city()).isEqualTo("Las Condes");
            assertThat(address.province()).isEqualTo("Metropolitana de Santiago");
            assertThat(address.zip()).isEqualTo("7550000");
            assertThat(address.countryCode()).isEqualTo("CL");
            assertThat(address.latitude()).isEqualByComparingTo("-33.4113");

            assertThat(order.lines()).hasSize(2);
            assertThat(order.lines().get(0).sku()).isEqualTo("TE-VERDE-100");
            assertThat(order.lines().get(0).quantity()).isEqualByComparingTo("3");
            assertThat(order.lines().get(0).unitWeightKg()).isEqualByComparingTo("0.12");
            assertThat(order.lines().get(1).sku()).as("blank SKU: the variant").isEqualTo("JUMPSELLER-12007");
        }

        @Test
        @DisplayName("order_canceled or a Canceled status is a cancellation; statuses are normalised")
        void cancellation() {
            ObjectNode body = (ObjectNode) fixture("jumpseller-order.json");
            assertThat(JumpsellerOrderMapper.map("order_canceled", body).cancelled()).isTrue();
            ((ObjectNode) body.get("order")).put("status", "Canceled");
            assertThat(JumpsellerOrderMapper.map("order_updated", body).cancelled()).isTrue();
            assertThat(JumpsellerOrderMapper.status("Pending Payment")).isEqualTo("pending_payment");
        }

        @Test
        @DisplayName("a body that is the order itself reads the same; a body without id is refused")
        void unwrappedAndInvalid() {
            JsonNode inner = fixture("jumpseller-order.json").get("order");
            assertThat(JumpsellerOrderMapper.map("order_paid", inner).externalId()).isEqualTo("10423");
            assertThatThrownBy(() -> JumpsellerOrderMapper.map("order_paid", JSON.readTree("{\"order\":{}}")))
                    .isInstanceOf(InvalidRequestException.class);
        }

        @Test
        @DisplayName("a missing Jumpseller-Event header reads as order_updated; Tiendanube's event is in the body")
        void topics() {
            assertThat(CommerceWebhookService.normaliseTopic(OrderConnectorType.JUMPSELLER, null, JSON.createObjectNode()))
                    .isEqualTo("order_updated");
            assertThat(CommerceWebhookService.normaliseTopic(OrderConnectorType.JUMPSELLER, " Order_Paid ",
                    JSON.createObjectNode())).isEqualTo("order_paid");
            assertThat(CommerceWebhookService.normaliseTopic(OrderConnectorType.TIENDANUBE, "ignored",
                    JSON.readTree("{\"event\":\"order/created\"}"))).isEqualTo("order/created");
            assertThat(CommerceWebhookService.topicsOf(OrderConnectorType.JUMPSELLER)).contains("order_canceled");
            assertThat(CommerceWebhookService.topicsOf(OrderConnectorType.TIENDANUBE)).contains("order/cancelled");
        }
    }

    @Nested
    class Tiendanube {

        @Test
        @DisplayName("identity, payment status, address with number/floor/barrio, offset without colon, weight and volume")
        void mapsAnOrder() {
            ConnectorOrder order = TiendanubeOrderMapper.map("order/created", fixture("tiendanube-order.json"));

            assertThat(order.externalId()).isEqualTo("1032457891");
            assertThat(order.externalNumber()).isEqualTo("#1458");
            assertThat(order.cancelled()).isFalse();
            assertThat(order.status()).isEqualTo("paid");
            assertThat(order.createdAt()).isEqualTo(OffsetDateTime.parse("2026-11-28T13:02:11Z"));
            assertThat(order.updatedAt()).isEqualTo(OffsetDateTime.parse("2026-11-28T13:05:40Z"));
            assertThat(order.requestedDate()).isNull();
            assertThat(order.customerName()).isEqualTo("Lucía Fernández");
            assertThat(order.phone()).isEqualTo("+54 9 11 5555 4444");
            assertThat(order.email()).isEqualTo("lucia.fernandez@example.com");
            assertThat(order.note()).isEqualTo("Tocar timbre 5B");

            ConnectorOrder.Address address = order.shipTo();
            assertThat(address.address1()).isEqualTo("Av. Corrientes 1234");
            assertThat(address.address2()).isEqualTo("5B, San Nicolás");
            assertThat(address.city()).isEqualTo("Ciudad Autónoma de Buenos Aires");
            assertThat(address.province()).isEqualTo("Capital Federal");
            assertThat(address.zip()).isEqualTo("1043");
            assertThat(address.countryCode()).isEqualTo("AR");

            assertThat(order.lines()).hasSize(2);
            assertThat(order.lines().get(0).sku()).isEqualTo("YM-1KG-S");
            assertThat(order.lines().get(0).quantity()).isEqualByComparingTo("3");
            assertThat(order.lines().get(0).unitWeightKg()).isEqualByComparingTo("1.00");
            // 10 x 25 x 8 cm = 2000 cm3 = 0.002 m3
            assertThat(order.lines().get(0).unitVolumeM3()).isEqualByComparingTo("0.0020");
            assertThat(order.lines().get(1).sku()).isEqualTo("TIENDANUBE-551040");
            assertThat(order.lines().get(1).unitVolumeM3()).as("no dimensions").isNull();
        }

        @Test
        @DisplayName("order/cancelled, status cancelled or a cancelled_at is a cancellation; the bare webhook body maps for it")
        void cancellation() {
            ObjectNode order = (ObjectNode) fixture("tiendanube-order.json");
            assertThat(TiendanubeOrderMapper.map("order/cancelled", order).cancelled()).isTrue();
            order.put("status", "cancelled");
            assertThat(TiendanubeOrderMapper.map("order/updated", order).cancelled()).isTrue();

            ConnectorOrder bare = TiendanubeOrderMapper.map("order/cancelled",
                    JSON.readTree("{\"store_id\":4567890,\"event\":\"order/cancelled\",\"id\":1032457891}"));
            assertThat(bare.externalId()).isEqualTo("1032457891");
            assertThat(bare.cancelled()).isTrue();
        }
    }

    @Nested
    class SapBusinessOne {

        private JsonNode envelope(int index, String kind) {
            ObjectNode envelope = JSON.createObjectNode();
            envelope.put("kind", kind);
            JsonNode document = fixture("sapb1-orders-page.json").get("value").get(index);
            envelope.set("document", document);
            ObjectNode partner = envelope.putObject("partner");
            partner.put("CardCode", "C20000");
            partner.put("CardName", "Distribuidora Andina S.A.C.");
            partner.put("Phone1", "01 3265500");
            partner.put("Cellular", "+51 987 111 222");
            partner.put("EmailAddress", "compras@andina.example");
            return envelope;
        }

        @Test
        @DisplayName("DocEntry is the key, DocNum (NumAtCard) the reference, DocDueDate the date, ship-to address, open lines")
        void mapsASalesOrder() {
            ConnectorOrder order = SapB1DocumentMapper.map(envelope(0, "Orders"), LIMA);

            assertThat(order.externalId()).isEqualTo("15");
            assertThat(order.externalNumber()).isEqualTo("1234 (OC-778)");
            assertThat(order.status()).isEqualTo("open");
            assertThat(order.cancelled()).isFalse();
            assertThat(order.requestedDate()).isEqualTo(LocalDate.of(2026, 12, 1));
            assertThat(order.updatedAt()).isEqualTo(OffsetDateTime.parse("2026-11-28T15:05:47-05:00"));
            assertThat(order.customerName()).isEqualTo("Distribuidora Andina S.A.C.");
            assertThat(order.phone()).isEqualTo("+51 987 111 222");
            assertThat(order.email()).isEqualTo("compras@andina.example");

            ConnectorOrder.Address address = order.shipTo();
            assertThat(address.name()).isEqualTo("Distribuidora Andina S.A.C. - ALMACEN ATE");
            assertThat(address.address1()).isEqualTo("Av. Nicolás Ayllón 2480");
            assertThat(address.address2()).isEqualTo("Zona Industrial");
            assertThat(address.city()).isEqualTo("Ate");
            assertThat(address.zip()).isEqualTo("15022");
            assertThat(address.countryCode()).isEqualTo("PE");

            // The third line is closed (already delivered) on an open order: it does not travel.
            assertThat(order.lines()).hasSize(2);
            assertThat(order.lines().get(0).sku()).isEqualTo("A00001");
            assertThat(order.lines().get(0).uom()).isEqualTo("CAJA");
            assertThat(order.lines().get(0).quantity()).isEqualByComparingTo(BigDecimal.valueOf(40));
            assertThat(order.lines().get(1).uom()).isEqualTo("UN");
            assertThat(SapB1DocumentMapper.cursorOf(envelope(0, "Orders").get("document"))).isEqualTo("2026-11-28|15:05:47");
        }

        @Test
        @DisplayName("a delivery keeps every line; a cancelled document reads as 'cancelled'")
        void deliveryAndCancellation() {
            assertThat(SapB1DocumentMapper.map(envelope(0, "DeliveryNotes"), LIMA).lines()).hasSize(3);

            ObjectNode cancelled = (ObjectNode) envelope(0, "Orders");
            ((ObjectNode) cancelled.get("document")).put("Cancelled", "tYES");
            ((ObjectNode) cancelled.get("document")).put("DocumentStatus", "bost_Close");
            assertThat(SapB1DocumentMapper.map(cancelled, LIMA).status()).isEqualTo("cancelled");
            assertThat(SapB1Document.DELIVERY_NOTES.entitySet()).isEqualTo("DeliveryNotes");
            assertThat(SapB1Document.ORDERS.entitySet()).isEqualTo("Orders");
        }

        @Test
        @DisplayName("the incremental query: open or cancelled, from the cursor, oldest first; a bad cursor reads from the start")
        void query() {
            assertThat(SapB1PollService.query("Orders", null))
                    .startsWith("Orders?$select=DocEntry,")
                    .contains("$filter=(DocumentStatus eq 'bost_Open' or Cancelled eq 'tYES')&")
                    .endsWith("&$orderby=UpdateDate asc,UpdateTime asc,DocEntry asc");
            assertThat(SapB1PollService.query("Orders", "2026-11-28|15:05:47"))
                    .contains(" and (UpdateDate gt '2026-11-28' or (UpdateDate eq '2026-11-28' and UpdateTime ge '15:05:47'))");
            assertThat(SapB1PollService.query("Orders", "2026-11-28|15:05:00")).contains("UpdateTime ge '15:05:00'");
            assertThat(SapB1PollService.query("Orders", "x' or 1 eq 1|y")).doesNotContain("1 eq 1");
        }

        @Test
        @DisplayName("a pinned fingerprint is normalised from the colon form and checked")
        void fingerprint() {
            String colons = "AB:".repeat(31) + "AB";
            assertThat(OrderConnectorService.fingerprint(colons)).isEqualTo("ab".repeat(32));
            assertThat(OrderConnectorService.fingerprint(" ")).isNull();
            assertThatThrownBy(() -> OrderConnectorService.fingerprint("abc")).isInstanceOf(InvalidRequestException.class);
        }
    }

    @Test
    @DisplayName("instants: ISO, offset without colon, 'UTC' suffix and a space before the offset")
    void flexibleInstants() {
        assertThat(ConnectorJson.flexibleDateTime("2026-11-28T13:02:11+0000"))
                .isEqualTo(OffsetDateTime.parse("2026-11-28T13:02:11Z"));
        assertThat(ConnectorJson.flexibleDateTime("2026-11-28 15:15:30 UTC"))
                .isEqualTo(OffsetDateTime.parse("2026-11-28T15:15:30Z"));
        assertThat(ConnectorJson.flexibleDateTime("2026-11-28 10:15:30 -0500"))
                .isEqualTo(OffsetDateTime.parse("2026-11-28T10:15:30-05:00"));
        assertThat(ConnectorJson.flexibleDateTime("2026-11-28T10:15:30-05:00"))
                .isEqualTo(OffsetDateTime.parse("2026-11-28T10:15:30-05:00"));
        assertThat(ConnectorJson.flexibleDateTime("not a date")).isNull();
    }
}
