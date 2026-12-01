package com.ebim.tms.integration.connector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.integration.connector.application.OdooPollService;
import com.ebim.tms.integration.connector.domain.WebhookSignature;
import com.ebim.tms.integration.connector.security.OrderConnectorWebhookSecurityConfig;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.TenantOperationGate;
import com.ebim.tms.shared.security.TestJwts;
import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * ADR-038 end to end on PostgreSQL: a connector is configured through the settings API, a Shopify or
 * WooCommerce webhook signed with its secret becomes a TMS order through the inbound intake, a replay is
 * recognised, a cancellation becomes a hold, a failure is retried, Odoo is pulled from a local stub, and
 * neither another tenant nor a suspended one gets anything written.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(OrderConnectorIntegrationTest.Overrides.class)
class OrderConnectorIntegrationTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    private static final UUID ORGANIZATION_A = UUID.fromString("88888888-0000-4000-8000-0000000000a1");
    private static final UUID ORGANIZATION_B = UUID.fromString("88888888-0000-4000-8000-0000000000b1");
    private static final UUID COMPANY_A = UUID.fromString("88888888-0000-4000-8000-0000000000c1");
    private static final UUID COMPANY_B = UUID.fromString("88888888-0000-4000-8000-0000000000c2");
    private static final UUID ADMIN_A = UUID.fromString("88888888-0000-4000-8000-0000000000e1");
    private static final UUID ADMIN_B = UUID.fromString("88888888-0000-4000-8000-0000000000e2");

    private static final AtomicInteger SEQUENCE = new AtomicInteger();
    private static final Set<UUID> SUSPENDED = ConcurrentHashMap.newKeySet();

    private static String jdbcUrl;
    private static String originA;
    private static String originB;
    private static StubOdooServer odoo;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OdooPollService polls;

    @TestConfiguration(proxyBeanMethods = false)
    static class Overrides {
        @Bean
        @Primary
        JwtDecoder testJwtDecoder() {
            return TestJwts.decoder();
        }

        /** ADR-021 switched per organization by the test. */
        @Bean
        @Primary
        TenantOperationGate switchableTenantOperation() {
            return (CompanyScope scope) -> SUSPENDED.contains(scope.organizationId())
                    ? Optional.of(new TenantOperationGate.Suspension("NON_PAYMENT", java.time.Instant.EPOCH))
                    : Optional.empty();
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws IOException {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_order_connectors");
        seed();
        odoo = new StubOdooServer();
        odoo.load(fixture("odoo-picking.json"));
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
        registry.add("tms.integration.webhooks.secret-key", () -> "connector-test-key-0123456789abcdef0123");
        // The stub Odoo is plain http on loopback.
        registry.add("tms.integration.webhooks.allow-insecure-targets", () -> "true");
        registry.add("tms.integration.webhooks.allow-private-network-targets", () -> "true");
        registry.add("tms.integration.webhooks.poll-interval", () -> "1h");
        registry.add("tms.customer-notifications.public-base-url", () -> "https://tms.example.test");
    }

    @AfterAll
    static void stopOdoo() {
        if (odoo != null) {
            odoo.close();
        }
    }

    @AfterEach
    void lift() {
        SUSPENDED.clear();
    }

    private static void seed() {
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%s', 'OCN-A', 'Connectors A'), ('%s', 'OCN-B', 'Connectors B');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%s', '%s', 'OCN-A', 'Tienda A', 'America/Lima'),
                    ('%s', '%s', 'OCN-B', 'Tienda B', 'America/Guayaquil');
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES
                    ('%s', 'ocn.admin.a@example.invalid', 'Admin A'),
                    ('%s', 'ocn.admin.b@example.invalid', 'Admin B');
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%s', '%s' FROM tms.app_user WHERE email = 'ocn.admin.a@example.invalid';
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%s', '%s' FROM tms.app_user WHERE email = 'ocn.admin.b@example.invalid';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m JOIN tms.role r ON r.code = 'COMPANY_ADMIN'
                WHERE m.company_id IN ('%s', '%s');
                """.formatted(ORGANIZATION_A, ORGANIZATION_B, COMPANY_A, ORGANIZATION_A, COMPANY_B, ORGANIZATION_B,
                ADMIN_A, ADMIN_B, ORGANIZATION_A, COMPANY_A, ORGANIZATION_B, COMPANY_B, COMPANY_A, COMPANY_B));
        originA = value("INSERT INTO tms.location (company_id, code, name) VALUES ('" + COMPANY_A
                + "', 'CD-OCN-A', 'CD Lima') RETURNING id");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + originA + "', 'ORIGIN')");
        originB = value("INSERT INTO tms.location (company_id, code, name) VALUES ('" + COMPANY_B
                + "', 'CD-OCN-B', 'CD Guayaquil') RETURNING id");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + originB + "', 'ORIGIN')");
    }

    // --- Shopify -------------------------------------------------------------------------------------

    @Test
    @DisplayName("Shopify: a signed orders/create becomes an order with its destination and phone; a replay is DUPLICATE; a newer update applies; an older one is stale")
    void shopifyCreatesUpdatesAndRecognisesReplays() throws Exception {
        Connector shop = connector(COMPANY_A, "SHOPIFY", null);
        ObjectNode order = (ObjectNode) fixture("shopify-order.json");
        order.put("id", 9000000 + SEQUENCE.incrementAndGet());
        byte[] body = JSON.writeValueAsBytes(order);

        shopify(shop, "orders/create", body, shop.secret)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("CREATED"));
        String externalId = order.get("id").asString();
        String orderRow = "SELECT %s FROM tms.transport_order WHERE company_id = '" + COMPANY_A
                + "' AND external_source = '" + shop.externalSource + "' AND external_reference = '" + externalId + "'";
        assertThat(value(orderRow.formatted("service_date::text || '|' || customer_reference || '|' || status")))
                .isEqualTo("2026-12-02|#1001|NOT_READY");
        String orderId = value(orderRow.formatted("id::text"));
        assertThat(value("SELECT count(*) FROM tms.transport_order_line WHERE order_id = '" + orderId + "'")).isEqualTo("2");
        assertThat(value("SELECT l.code || '|' || l.latitude || '|' || l.external_system FROM tms.transport_order o"
                + " JOIN tms.location l ON l.id = o.destination_id WHERE o.id = '" + orderId + "'"))
                // Matched by code across the company's shops: the first connector that saw the address created it.
                .startsWith("SH-").contains("|-12.1255").contains("|SHOPIFY-");
        assertThat(value("SELECT phone FROM tms.order_notification_contact WHERE order_id = '" + orderId + "'"))
                .isEqualTo("+51 987 654 321");
        // The audit trail names the connector's credential, not a person.
        assertThat(value("SELECT actor_machine_label FROM tms.audit_event WHERE aggregate_id = '" + orderId
                + "' ORDER BY occurred_at LIMIT 1")).startsWith("integration-client:tmsc_");

        // The very same bytes again: Shopify's retry, or a replayed capture.
        shopify(shop, "orders/create", body, shop.secret)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("DUPLICATE"));

        ObjectNode newer = order.deepCopy();
        newer.put("updated_at", "2026-11-28T11:00:00-05:00");
        ((ObjectNode) newer.get("line_items").get(0)).put("quantity", 3);
        shopify(shop, "orders/updated", JSON.writeValueAsBytes(newer), shop.secret)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("UPDATED"));
        assertThat(value("SELECT quantity::int FROM tms.transport_order_line WHERE order_id = '" + orderId
                + "' AND line_number = 1")).isEqualTo("3");

        ObjectNode older = order.deepCopy();
        older.put("updated_at", "2026-11-28T10:30:00-05:00");
        older.put("note", "changed in between");
        shopify(shop, "orders/updated", JSON.writeValueAsBytes(older), shop.secret)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("SKIPPED"));
        assertThat(value("SELECT quantity::int FROM tms.transport_order_line WHERE order_id = '" + orderId
                + "' AND line_number = 1")).as("a stale delivery does not roll the order back").isEqualTo("3");

        mockMvc.perform(asAdmin(get("/api/v1/order-connectors/" + shop.id + "/events"), ADMIN_A, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(3)));
        mockMvc.perform(asAdmin(get("/api/v1/order-connectors/order-sources/" + orderId), ADMIN_A, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].connectorName").value(shop.name))
                .andExpect(jsonPath("$[0].externalNumber").value("#1001"));
        // A processed event keeps no customer data.
        assertThat(value("SELECT count(*) FROM tms.order_connector_event WHERE connector_id = '" + shop.id
                + "' AND payload IS NOT NULL")).isEqualTo("0");
    }

    @Test
    @DisplayName("Shopify: wrong or missing signature is 401 and stores nothing; unknown connector or wrong platform is 404")
    void signatureAndRoutingRules() throws Exception {
        Connector shop = connector(COMPANY_A, "SHOPIFY", null);
        byte[] body = JSON.writeValueAsBytes(fixture("shopify-order.json"));

        shopify(shop, "orders/create", body, "not-the-secret-at-all")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.result").value("INVALID_SIGNATURE"));
        mockMvc.perform(post(shop.webhookPath).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("X-Shopify-Topic", "orders/create"))
                .andExpect(status().isUnauthorized());
        assertThat(value("SELECT count(*) FROM tms.order_connector_event WHERE connector_id = '" + shop.id + "'"))
                .isEqualTo("0");

        mockMvc.perform(post("/integration/v1/connectors/" + UUID.randomUUID() + "/shopify")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/integration/v1/connectors/" + shop.id + "/woocommerce")
                        .contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("X-WC-Webhook-Topic", "order.created")
                        .header("X-WC-Webhook-Signature", WebhookSignature.sign(body, shop.secret)))
                .andExpect(status().isNotFound());
        // A GET on the webhook route is not served by this chain.
        mockMvc.perform(get(shop.webhookPath)).andExpect(status().is4xxClientError());

        // Security review NS-01: an anonymous caller cannot make the server buffer an unbounded body,
        // whether or not the connector id exists.
        byte[] oversized = new byte[OrderConnectorWebhookSecurityConfig.MAX_BODY_BYTES + 1];
        for (String path : List.of(shop.webhookPath, "/integration/v1/connectors/" + UUID.randomUUID() + "/shopify")) {
            mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(oversized)
                            .header("X-Shopify-Topic", "orders/create"))
                    .andExpect(status().isPayloadTooLarge());
        }
        assertThat(value("SELECT count(*) FROM tms.order_connector_event WHERE connector_id = '" + shop.id + "'"))
                .isEqualTo("0");
    }

    @Test
    @DisplayName("Shopify: orders/cancelled places a blocking hold attributed to the connector credential, never a cancel")
    void cancellationIsAHold() throws Exception {
        Connector shop = connector(COMPANY_A, "SHOPIFY", null);
        ObjectNode order = (ObjectNode) fixture("shopify-order.json");
        order.put("id", 9100000 + SEQUENCE.incrementAndGet());
        shopify(shop, "orders/create", JSON.writeValueAsBytes(order), shop.secret)
                .andExpect(jsonPath("$.result").value("CREATED"));

        order.put("cancelled_at", "2026-11-28T12:00:00-05:00");
        order.put("updated_at", "2026-11-28T12:00:01-05:00");
        shopify(shop, "orders/cancelled", JSON.writeValueAsBytes(order), shop.secret)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("HELD"));
        String orderId = value("SELECT id FROM tms.transport_order WHERE external_source = '" + shop.externalSource
                + "' AND external_reference = '" + order.get("id").asString() + "'");
        assertThat(value("SELECT status FROM tms.transport_order WHERE id = '" + orderId + "'")).isEqualTo("NOT_READY");
        assertThat(value("SELECT reason_code || '|' || source || '|' || blocking || '|' || created_by_client"
                + " FROM tms.order_hold WHERE order_id = '" + orderId + "'"))
                .isEqualTo("SHOPIFY_CANCELLED|INTEGRATION|true|" + shop.integrationClientId);

        ObjectNode unknown = (ObjectNode) fixture("shopify-order.json");
        unknown.put("id", 9200000 + SEQUENCE.incrementAndGet());
        shopify(shop, "orders/cancelled", JSON.writeValueAsBytes(unknown), shop.secret)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("SKIPPED"));
    }

    // --- WooCommerce ---------------------------------------------------------------------------------

    @Test
    @DisplayName("WooCommerce: the activation ping is answered, order.created creates, order.deleted holds")
    void wooCommerce() throws Exception {
        Connector woo = connector(COMPANY_B, "WOOCOMMERCE", null);
        mockMvc.perform(post(woo.webhookPath).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .content("webhook_id=12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("PING"));

        ObjectNode order = (ObjectNode) fixture("woocommerce-order.json");
        order.put("id", 700 + SEQUENCE.incrementAndGet());
        woo(woo, "order.created", JSON.writeValueAsBytes(order), woo.secret)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("CREATED"));
        assertThat(value("SELECT service_date::text || '|' || customer_name FROM tms.transport_order WHERE company_id = '"
                + COMPANY_B + "' AND external_source = '" + woo.externalSource + "' AND external_reference = '"
                + order.get("id").asString() + "'")).isEqualTo("2026-12-03|Carlos Andrade");

        woo(woo, "order.deleted", ("{\"id\":" + order.get("id").asString() + "}").getBytes(StandardCharsets.UTF_8),
                woo.secret)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("HELD"));
    }

    @Test
    @DisplayName("a FAILED event (no country, none configured) is retried after the connector is fixed, and keeps its payload only until then")
    void failedEventIsRetried() throws Exception {
        Connector woo = connector(COMPANY_B, "WOOCOMMERCE", null);
        ObjectNode order = (ObjectNode) fixture("woocommerce-order.json");
        order.put("id", 800 + SEQUENCE.incrementAndGet());
        ((ObjectNode) order.get("shipping")).put("country", "");
        ((ObjectNode) order.get("billing")).put("country", "");
        String response = woo(woo, "order.created", JSON.writeValueAsBytes(order), woo.secret)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("FAILED"))
                .andReturn().getResponse().getContentAsString();
        String eventId = JsonPath.read(response, "$.eventId");
        assertThat(value("SELECT (payload IS NOT NULL)::text || '|' || detail FROM tms.order_connector_event WHERE id = '"
                + eventId + "'")).startsWith("true|").contains("país");

        String current = mockMvc.perform(asAdmin(get("/api/v1/order-connectors/" + woo.id), ADMIN_B, COMPANY_B))
                .andReturn().getResponse().getContentAsString();
        Number version = JsonPath.read(current, "$.version");
        mockMvc.perform(asAdmin(put("/api/v1/order-connectors/" + woo.id), ADMIN_B, COMPANY_B)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + woo.name + "\",\"originId\":\"" + originB + "\",\"defaultCountry\":\"EC\","
                                + "\"version\":" + version + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultCountry").value("EC"))
                .andExpect(jsonPath("$.enabled").value(true));

        mockMvc.perform(asAdmin(post("/api/v1/order-connectors/" + woo.id + "/events/" + eventId + "/retry"), ADMIN_B,
                        COMPANY_B))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.attempts").value(2))
                .andExpect(jsonPath("$.retryable").value(false));
        assertThat(value("SELECT (payload IS NULL)::text FROM tms.order_connector_event WHERE id = '" + eventId + "'"))
                .isEqualTo("true");
    }

    // --- tenancy and lifecycle ----------------------------------------------------------------------

    @Test
    @DisplayName("tenant isolation: another company neither sees the connector nor its events, and its secret opens nothing here")
    void tenantIsolation() throws Exception {
        Connector shopA = connector(COMPANY_A, "SHOPIFY", null);
        Connector shopB = connector(COMPANY_B, "SHOPIFY", null);

        mockMvc.perform(asAdmin(get("/api/v1/order-connectors/" + shopA.id), ADMIN_B, COMPANY_B))
                .andExpect(status().isNotFound());
        mockMvc.perform(asAdmin(get("/api/v1/order-connectors/" + shopA.id + "/events"), ADMIN_B, COMPANY_B))
                .andExpect(status().isNotFound());
        mockMvc.perform(asAdmin(get("/api/v1/order-connectors"), ADMIN_B, COMPANY_B))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id=='" + shopA.id + "')]").isEmpty());
        // Company B's admin asking about company A: refused by the company scope before any of this runs.
        mockMvc.perform(asAdmin(get("/api/v1/order-connectors/" + shopA.id), ADMIN_B, COMPANY_A))
                .andExpect(status().isForbidden());

        // B's secret on A's URL: a different secret, so the signature does not verify.
        byte[] body = JSON.writeValueAsBytes(fixture("shopify-order.json"));
        shopify(shopA, "orders/create", body, shopB.secret).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("a suspended organization's webhook is 423 and stores nothing; a disabled connector is 409")
    void suspendedAndDisabled() throws Exception {
        Connector shop = connector(COMPANY_A, "SHOPIFY", null);
        byte[] body = JSON.writeValueAsBytes(fixture("shopify-order.json"));

        SUSPENDED.add(ORGANIZATION_A);
        shopify(shop, "orders/create", body, shop.secret)
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.error").value("TENANT_SUSPENDED"));
        assertThat(value("SELECT count(*) FROM tms.order_connector_event WHERE connector_id = '" + shop.id + "'"))
                .isEqualTo("0");
        SUSPENDED.clear();

        mockMvc.perform(asAdmin(post("/api/v1/order-connectors/" + shop.id + "/disable"), ADMIN_A, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
        shopify(shop, "orders/create", body, shop.secret)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.result").value("DISABLED"));
        assertThat(value("SELECT count(*) FROM tms.order_connector_event WHERE connector_id = '" + shop.id + "'"))
                .isEqualTo("0");
    }

    // --- Odoo ----------------------------------------------------------------------------------------

    @Test
    @DisplayName("Odoo: test connection, sync creates from stock.picking, a re-sync is DUPLICATE, a cancel holds, the poller claims, write-back posts notes")
    void odooPull() throws Exception {
        Connector erp = connector(COMPANY_A, "ODOO", odoo.baseUrl());

        // Security review NS-07: pointing the connector at another server takes the API key again; the sealed
        // one would otherwise be delivered there by the next test or poll.
        String current = mockMvc.perform(asAdmin(get("/api/v1/order-connectors/" + erp.id), ADMIN_A, COMPANY_A))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String storedUrl = value("SELECT odoo_base_url FROM tms.order_connector WHERE id = '" + erp.id + "'");
        java.net.URI base = java.net.URI.create(odoo.baseUrl());
        ObjectNode moved = JSON.createObjectNode();
        moved.put("name", erp.name);
        moved.put("originId", originA);
        moved.put("version", ((Number) JsonPath.read(current, "$.version")).longValue());
        moved.put("odooBaseUrl", base.getScheme() + "://" + base.getHost() + ":" + (base.getPort() + 1));
        moved.put("odooDatabase", StubOdooServer.DATABASE);
        moved.put("odooUsername", StubOdooServer.USER);
        mockMvc.perform(asAdmin(put("/api/v1/order-connectors/" + erp.id), ADMIN_A, COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(moved)))
                .andExpect(status().isBadRequest());
        assertThat(value("SELECT odoo_base_url FROM tms.order_connector WHERE id = '" + erp.id + "'"))
                .isEqualTo(storedUrl);

        mockMvc.perform(asAdmin(post("/api/v1/order-connectors/" + erp.id + "/test"), ADMIN_A, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true))
                .andExpect(jsonPath("$.pendingDeliveries").value(1));

        mockMvc.perform(asAdmin(post("/api/v1/order-connectors/" + erp.id + "/sync"), ADMIN_A, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(1))
                .andExpect(jsonPath("$.created").value(1))
                .andExpect(jsonPath("$.writtenBack").value(1))
                .andExpect(jsonPath("$.cursor").value("2026-11-28 15:05:47"));
        String orderNumber = value("SELECT order_number FROM tms.transport_order WHERE external_source = '"
                + erp.externalSource + "' AND external_reference = '412'");
        assertThat(value("SELECT service_date::text FROM tms.transport_order WHERE order_number = '" + orderNumber + "'"))
                .isEqualTo("2026-12-01");
        assertThat(odoo.notes).anySatisfy(note -> assertThat(note).startsWith("412|").contains(orderNumber)
                .contains("https://tms.example.test/t/"));
        assertThat(value("SELECT poll_cursor || '|' || (last_poll_error IS NULL) FROM tms.order_connector WHERE id = '"
                + erp.id + "'")).isEqualTo("2026-11-28 15:05:47|true");

        mockMvc.perform(asAdmin(post("/api/v1/order-connectors/" + erp.id + "/sync"), ADMIN_A, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(0))
                .andExpect(jsonPath("$.duplicates").value(1));

        odoo.touch(412, "cancel", "2026-11-28 16:00:00");
        mockMvc.perform(asAdmin(post("/api/v1/order-connectors/" + erp.id + "/sync"), ADMIN_A, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.held").value(1));
        assertThat(value("SELECT reason_code FROM tms.order_hold h JOIN tms.transport_order o ON o.id = h.order_id"
                + " WHERE o.order_number = '" + orderNumber + "'")).isEqualTo("ODOO_CANCELLED");

        // The scheduler's claim: a due connector is leased (SKIP LOCKED) and polled in its company.
        execute("UPDATE tms.order_connector SET next_poll_at = NULL WHERE id = '" + erp.id + "'");
        assertThat(polls.pollDue()).isGreaterThanOrEqualTo(1);
        assertThat(value("SELECT (next_poll_at > now())::text FROM tms.order_connector WHERE id = '" + erp.id + "'"))
                .isEqualTo("true");

        // Suspended: the poll writes nothing and keeps the cursor.
        SUSPENDED.add(ORGANIZATION_A);
        odoo.touch(412, "assigned", "2026-11-28 17:00:00");
        mockMvc.perform(asAdmin(post("/api/v1/order-connectors/" + erp.id + "/sync"), ADMIN_A, COMPANY_A))
                .andExpect(status().isLocked());
        SUSPENDED.clear();
    }

    // --- helpers -------------------------------------------------------------------------------------

    private record Connector(String id, String name, String externalSource, String webhookPath, String secret,
            String integrationClientId) {
    }

    private Connector connector(UUID company, String type, String odooUrl) throws Exception {
        UUID admin = company.equals(COMPANY_A) ? ADMIN_A : ADMIN_B;
        String origin = company.equals(COMPANY_A) ? originA : originB;
        String name = type + " " + SEQUENCE.incrementAndGet();
        String secret = odooUrl != null ? StubOdooServer.API_KEY : "whsec_" + UUID.randomUUID().toString().replace("-", "");
        ObjectNode request = JSON.createObjectNode();
        request.put("type", type);
        request.put("name", name);
        request.put("originId", origin);
        request.put("secret", secret);
        request.put("enabled", true);
        if (odooUrl != null) {
            request.put("odooBaseUrl", odooUrl);
            request.put("odooDatabase", StubOdooServer.DATABASE);
            request.put("odooUsername", StubOdooServer.USER);
            request.put("odooWriteBack", true);
        }
        String response = mockMvc.perform(asAdmin(post("/api/v1/order-connectors"), admin, company)
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.keyConfigured").value(true))
                .andReturn().getResponse().getContentAsString();
        assertThat(response).doesNotContain(secret);
        return new Connector(JsonPath.read(response, "$.id"), name, JsonPath.read(response, "$.externalSource"),
                JsonPath.read(response, "$.webhookPath"), secret, JsonPath.read(response, "$.integrationClientId"));
    }

    private ResultActions shopify(Connector connector, String topic, byte[] body, String secret) throws Exception {
        return mockMvc.perform(post(connector.webhookPath).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("X-Shopify-Topic", topic)
                .header("X-Shopify-Hmac-Sha256", WebhookSignature.sign(body, secret))
                .header("X-Shopify-Webhook-Id", UUID.randomUUID().toString()));
    }

    private ResultActions woo(Connector connector, String topic, byte[] body, String secret) throws Exception {
        return mockMvc.perform(post(connector.webhookPath).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("X-WC-Webhook-Topic", topic)
                .header("X-WC-Webhook-Signature", WebhookSignature.sign(body, secret))
                .header("X-WC-Webhook-Delivery-ID", String.valueOf(SEQUENCE.incrementAndGet())));
    }

    private static MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder builder, UUID admin, UUID company) {
        return builder.header("Authorization", "Bearer " + TestJwts.validFor(admin))
                .header(ApiHeaders.COMPANY_ID, company.toString());
    }

    static JsonNode fixture(String name) {
        try (InputStream in = OrderConnectorIntegrationTest.class.getResourceAsStream("/connectors/" + name)) {
            return JSON.readTree(in);
        } catch (IOException missing) {
            throw new UncheckedIOException(missing);
        }
    }

    private static String value(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl);
                var statement = connection.createStatement();
                var resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getString(1);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not run " + sql, failed);
        }
    }

    private static void execute(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl);
                var statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not run " + sql, failed);
        }
    }
}
