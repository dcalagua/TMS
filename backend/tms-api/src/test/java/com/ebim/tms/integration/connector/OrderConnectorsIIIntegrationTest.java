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
import com.ebim.tms.integration.connector.domain.WebhookSignature;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.TenantOperationGate;
import com.ebim.tms.shared.security.TestJwts;
import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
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
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * ADR-038 addendum (V92) end to end on PostgreSQL: a Jumpseller webhook signed with the hooks token, a
 * Tiendanube webhook signed with the app secret whose order is then read from a local stub of the Tiendanube
 * API, and SAP Business One pulled from a local stub Service Layer (login, paging, logout, write-back of the
 * tracking link, cancellation hold) - and neither another tenant nor a suspended one gets anything written.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(OrderConnectorsIIIntegrationTest.Overrides.class)
class OrderConnectorsIIIntegrationTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    private static final UUID ORGANIZATION_A = UUID.fromString("99999999-0000-4000-8000-0000000000a1");
    private static final UUID ORGANIZATION_B = UUID.fromString("99999999-0000-4000-8000-0000000000b1");
    private static final UUID COMPANY_A = UUID.fromString("99999999-0000-4000-8000-0000000000c1");
    private static final UUID COMPANY_B = UUID.fromString("99999999-0000-4000-8000-0000000000c2");
    private static final UUID ADMIN_A = UUID.fromString("99999999-0000-4000-8000-0000000000e1");
    private static final UUID ADMIN_B = UUID.fromString("99999999-0000-4000-8000-0000000000e2");
    private static final String USER_AGENT = "TMS by EBIM test (qa@example.invalid)";

    private static final AtomicInteger SEQUENCE = new AtomicInteger();
    private static final Set<UUID> SUSPENDED = ConcurrentHashMap.newKeySet();

    private static String jdbcUrl;
    private static String originA;
    private static String originB;
    private static StubTiendanubeServer tiendanube;
    private static StubSapB1Server b1;

    @Autowired
    private MockMvc mockMvc;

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
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_order_connectors_ii");
        seed();
        tiendanube = new StubTiendanubeServer();
        b1 = new StubSapB1Server();
        b1.load(OrderConnectorIntegrationTest.fixture("sapb1-orders-page.json"));
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
        registry.add("tms.integration.webhooks.secret-key", () -> "connector-test-key-0123456789abcdef0123");
        // The stubs are plain http on loopback.
        registry.add("tms.integration.webhooks.allow-insecure-targets", () -> "true");
        registry.add("tms.integration.webhooks.allow-private-network-targets", () -> "true");
        registry.add("tms.integration.webhooks.poll-interval", () -> "1h");
        registry.add("tms.customer-notifications.public-base-url", () -> "https://tms.example.test");
        registry.add("tms.connectors.tiendanube.api-base-url", tiendanube::apiBaseUrl);
        registry.add("tms.connectors.tiendanube.user-agent", () -> USER_AGENT);
        // One document per page, so a sync walks Service Layer's nextLink.
        registry.add("tms.connectors.sapb1.page-size", () -> "1");
    }

    @AfterAll
    static void stopStubs() {
        if (tiendanube != null) {
            tiendanube.close();
        }
        if (b1 != null) {
            b1.close();
        }
    }

    @AfterEach
    void lift() {
        SUSPENDED.clear();
        tiendanube.failing.set(false);
    }

    private static void seed() {
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%s', 'OC2-A', 'Connectors II A'), ('%s', 'OC2-B', 'Connectors II B');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%s', '%s', 'OC2-A', 'Comercial A', 'America/Lima'),
                    ('%s', '%s', 'OC2-B', 'Comercial B', 'America/Santiago');
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES
                    ('%s', 'oc2.admin.a@example.invalid', 'Admin A'),
                    ('%s', 'oc2.admin.b@example.invalid', 'Admin B');
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%s', '%s' FROM tms.app_user WHERE email = 'oc2.admin.a@example.invalid';
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%s', '%s' FROM tms.app_user WHERE email = 'oc2.admin.b@example.invalid';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m JOIN tms.role r ON r.code = 'COMPANY_ADMIN'
                WHERE m.company_id IN ('%s', '%s');
                """.formatted(ORGANIZATION_A, ORGANIZATION_B, COMPANY_A, ORGANIZATION_A, COMPANY_B, ORGANIZATION_B,
                ADMIN_A, ADMIN_B, ORGANIZATION_A, COMPANY_A, ORGANIZATION_B, COMPANY_B, COMPANY_A, COMPANY_B));
        originA = value("INSERT INTO tms.location (company_id, code, name) VALUES ('" + COMPANY_A
                + "', 'CD-OC2-A', 'CD Lima') RETURNING id");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + originA + "', 'ORIGIN')");
        originB = value("INSERT INTO tms.location (company_id, code, name) VALUES ('" + COMPANY_B
                + "', 'CD-OC2-B', 'CD Santiago') RETURNING id");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + originB + "', 'ORIGIN')");
    }

    // --- Jumpseller ----------------------------------------------------------------------------------

    @Test
    @DisplayName("Jumpseller: a signed order_created creates the order; a replay is DUPLICATE; a pending payment is skipped; order_canceled holds")
    void jumpseller() throws Exception {
        Connector shop = connector(COMPANY_A, "JUMPSELLER", null);
        ObjectNode body = (ObjectNode) OrderConnectorIntegrationTest.fixture("jumpseller-order.json");
        ObjectNode order = (ObjectNode) body.get("order");
        order.put("id", 20000 + SEQUENCE.incrementAndGet());
        byte[] bytes = JSON.writeValueAsBytes(body);

        jumpseller(shop, "order_created", bytes, shop.secret)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("CREATED"));
        String row = "SELECT %s FROM tms.transport_order WHERE company_id = '" + COMPANY_A + "' AND external_source = '"
                + shop.externalSource + "' AND external_reference = '" + order.get("id").asString() + "'";
        assertThat(value(row.formatted("service_date::text || '|' || customer_reference || '|' || customer_name")))
                .isEqualTo("2026-12-02|#" + order.get("id").asString() + "|Camila Rojas");
        String orderId = value(row.formatted("id::text"));
        assertThat(value("SELECT count(*) FROM tms.transport_order_line WHERE order_id = '" + orderId + "'")).isEqualTo("2");
        assertThat(value("SELECT l.code || '|' || l.province || '|' || l.country FROM tms.transport_order o"
                + " JOIN tms.location l ON l.id = o.destination_id WHERE o.id = '" + orderId + "'"))
                .startsWith("JS-").endsWith("|Las Condes|CL");
        assertThat(value("SELECT phone FROM tms.order_notification_contact WHERE order_id = '" + orderId + "'"))
                .isEqualTo("+56 9 8765 4321");

        jumpseller(shop, "order_created", bytes, shop.secret)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("DUPLICATE"));
        jumpseller(shop, "order_created", bytes, "not-the-hooks-token")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.result").value("INVALID_SIGNATURE"));

        ObjectNode pending = body.deepCopy();
        ((ObjectNode) pending.get("order")).put("id", 30000 + SEQUENCE.incrementAndGet());
        ((ObjectNode) pending.get("order")).put("status", "Pending Payment");
        jumpseller(shop, "order_created", JSON.writeValueAsBytes(pending), shop.secret)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("SKIPPED"));

        ObjectNode canceled = body.deepCopy();
        ((ObjectNode) canceled.get("order")).put("status", "Canceled");
        ((ObjectNode) canceled.get("order")).put("updated_at", "2026-11-28 18:00:00 UTC");
        jumpseller(shop, "order_canceled", JSON.writeValueAsBytes(canceled), shop.secret)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("HELD"));
        assertThat(value("SELECT reason_code || '|' || blocking FROM tms.order_hold WHERE order_id = '" + orderId + "'"))
                .isEqualTo("JUMPSELLER_CANCELLED|true");
        assertThat(value("SELECT count(*) FROM tms.order_connector_event WHERE connector_id = '" + shop.id
                + "' AND payload IS NOT NULL")).isEqualTo("0");
    }

    // --- Tiendanube ----------------------------------------------------------------------------------

    @Test
    @DisplayName("Tiendanube: the signed id-only webhook reads the order from the API and creates it; replay, update, cancel; another store, bad signature and an API outage store nothing")
    void tiendanube() throws Exception {
        String store = String.valueOf(4_500_000 + SEQUENCE.incrementAndGet());
        Connector shop = connector(COMPANY_A, "TIENDANUBE", store);
        long orderId = 1_000_000_000L + SEQUENCE.incrementAndGet();
        ObjectNode order = (ObjectNode) OrderConnectorIntegrationTest.fixture("tiendanube-order.json");
        order.put("id", orderId);
        order.put("store_id", store);
        tiendanube.put(store, order);

        tiendanube(shop, webhook(store, "order/created", orderId), shop.secret)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("CREATED"));
        assertThat(tiendanube.requests).contains("GET /v1/" + store + "/orders/" + orderId);
        assertThat(tiendanube.userAgents).contains(USER_AGENT);
        String row = "SELECT %s FROM tms.transport_order WHERE external_source = '" + shop.externalSource
                + "' AND external_reference = '" + orderId + "'";
        assertThat(value(row.formatted("customer_reference || '|' || customer_name"))).isEqualTo("#1458|Lucía Fernández");
        String tmsOrder = value(row.formatted("id::text"));

        // Tiendanube retrying the same webhook: the order read is the same, so is the event.
        tiendanube(shop, webhook(store, "order/created", orderId), shop.secret)
                .andExpect(jsonPath("$.result").value("DUPLICATE"));

        ObjectNode changed = order.deepCopy();
        changed.put("updated_at", "2026-11-28T14:00:00+0000");
        ((ObjectNode) changed.get("products").get(0)).put("quantity", 5);
        tiendanube.put(store, changed);
        tiendanube(shop, webhook(store, "order/updated", orderId), shop.secret)
                .andExpect(jsonPath("$.result").value("UPDATED"));
        assertThat(value("SELECT quantity::int FROM tms.transport_order_line WHERE order_id = '" + tmsOrder
                + "' AND line_number = 1")).isEqualTo("5");

        int before = tiendanube.requests.size();
        String events = "SELECT count(*) FROM tms.order_connector_event WHERE connector_id = '" + shop.id + "'";
        String stored = value(events);
        // Another store's webhook, validly signed with the same app secret: ignored, nothing read or stored.
        tiendanube(shop, webhook("999", "order/created", orderId), shop.secret)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("IGNORED"));
        tiendanube(shop, webhook(store, "order/created", orderId), "not-the-app-secret")
                .andExpect(status().isUnauthorized());
        assertThat(tiendanube.requests).hasSize(before);
        tiendanube.failing.set(true);
        tiendanube(shop, webhook(store, "order/updated", orderId), shop.secret)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.result").value("UPSTREAM_UNAVAILABLE"));
        tiendanube.failing.set(false);
        assertThat(value(events)).isEqualTo(stored);

        ObjectNode cancelled = changed.deepCopy();
        cancelled.put("status", "cancelled");
        cancelled.put("cancelled_at", "2026-11-28T15:00:00+0000");
        cancelled.put("updated_at", "2026-11-28T15:00:00+0000");
        tiendanube.put(store, cancelled);
        tiendanube(shop, webhook(store, "order/cancelled", orderId), shop.secret)
                .andExpect(jsonPath("$.result").value("HELD"));
        assertThat(value("SELECT reason_code FROM tms.order_hold WHERE order_id = '" + tmsOrder + "'"))
                .isEqualTo("TIENDANUBE_CANCELLED");

        // «Probar conexión»: the token reads the store's webhooks; all three point here.
        ArrayNode hooks = JSON.createArrayNode();
        for (String event : new String[] {"order/created", "order/updated", "order/cancelled"}) {
            ObjectNode hook = hooks.addObject();
            hook.put("id", SEQUENCE.incrementAndGet());
            hook.put("event", event);
            hook.put("url", "https://tms-api.example.test" + shop.webhookPath);
        }
        tiendanube.webhooks.put(store, hooks);
        mockMvc.perform(asAdmin(post("/api/v1/order-connectors/" + shop.id + "/test"), ADMIN_A, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true));
    }

    @Test
    @DisplayName("Tiendanube: a connector without its access token cannot be enabled; the view never carries the token")
    void tiendanubeNeedsItsToken() throws Exception {
        ObjectNode request = JSON.createObjectNode();
        request.put("type", "TIENDANUBE");
        request.put("name", "Tienda sin token " + SEQUENCE.incrementAndGet());
        request.put("originId", originA);
        request.put("storeId", "123456");
        request.put("secret", "tiendanube-app-secret-xyz");
        request.put("enabled", true);
        mockMvc.perform(asAdmin(post("/api/v1/order-connectors"), ADMIN_A, COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(request)))
                .andExpect(status().isConflict());

        request.put("enabled", false);
        request.put("apiToken", "tn-access-token-0123456789abcdef");
        String response = mockMvc.perform(asAdmin(post("/api/v1/order-connectors"), ADMIN_A, COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.apiTokenConfigured").value(true))
                .andExpect(jsonPath("$.apiTokenHint").value("cdef"))
                .andExpect(jsonPath("$.storeId").value("123456"))
                .andExpect(jsonPath("$.webhookPath").value(org.hamcrest.Matchers.endsWith("/tiendanube")))
                .andReturn().getResponse().getContentAsString();
        assertThat(response).doesNotContain("tn-access-token-0123456789abcdef").doesNotContain("tiendanube-app-secret-xyz");
    }

    // --- SAP Business One ------------------------------------------------------------------------------

    @Test
    @DisplayName("SAP B1: test connection, a paged sync creates both orders and writes the tracking link into Comments, a re-sync is DUPLICATE, a cancelled order holds")
    void sapBusinessOne() throws Exception {
        Connector erp = connector(COMPANY_A, "SAP_B1", null);

        mockMvc.perform(asAdmin(post("/api/v1/order-connectors/" + erp.id + "/test"), ADMIN_A, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true))
                .andExpect(jsonPath("$.pendingDeliveries").value(2));

        int pagesBefore = b1.pageRequests.get();
        mockMvc.perform(asAdmin(post("/api/v1/order-connectors/" + erp.id + "/sync"), ADMIN_A, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(2))
                .andExpect(jsonPath("$.created").value(2))
                .andExpect(jsonPath("$.writtenBack").value(2))
                .andExpect(jsonPath("$.cursor").value("2026-11-28|16:20:00"));
        assertThat(b1.pageRequests.get() - pagesBefore).as("one document per page: two pages").isEqualTo(2);
        assertThat(b1.logouts.get()).as("every login is closed").isEqualTo(b1.logins.get());

        String row = "SELECT %s FROM tms.transport_order WHERE external_source = '" + erp.externalSource
                + "' AND external_reference = '15'";
        assertThat(value(row.formatted("service_date::text || '|' || customer_reference")))
                .isEqualTo("2026-12-01|1234 (OC-778)");
        String orderNumber = value(row.formatted("order_number"));
        assertThat(value("SELECT count(*) FROM tms.transport_order_line l JOIN tms.transport_order o ON o.id = l.order_id"
                + " WHERE o.order_number = '" + orderNumber + "'")).as("the closed line does not travel").isEqualTo("2");
        assertThat(b1.patches).anySatisfy(patch -> assertThat(patch)
                .startsWith("15|{\"Comments\":\"Entregar por la puerta de servicio. | TMS " + orderNumber + ": https://tms.example.test/t/"));
        assertThat(value("SELECT poll_cursor || '|' || (last_poll_error IS NULL) FROM tms.order_connector WHERE id = '"
                + erp.id + "'")).isEqualTo("2026-11-28|16:20:00|true");

        // Equal timestamps are re-read at the boundary and recognised.
        mockMvc.perform(asAdmin(post("/api/v1/order-connectors/" + erp.id + "/sync"), ADMIN_A, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(0))
                .andExpect(jsonPath("$.duplicates").value(1));

        b1.cancel(15, "17:00:00");
        mockMvc.perform(asAdmin(post("/api/v1/order-connectors/" + erp.id + "/sync"), ADMIN_A, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.held").value(1));
        assertThat(value("SELECT reason_code FROM tms.order_hold h JOIN tms.transport_order o ON o.id = h.order_id"
                + " WHERE o.order_number = '" + orderNumber + "'")).isEqualTo("SAP_B1_CANCELLED");

        // NS-07 for SAP B1: another server (or another pinned certificate) takes the password again.
        String current = mockMvc.perform(asAdmin(get("/api/v1/order-connectors/" + erp.id), ADMIN_A, COMPANY_A))
                .andReturn().getResponse().getContentAsString();
        ObjectNode moved = JSON.createObjectNode();
        moved.put("name", erp.name);
        moved.put("originId", originA);
        moved.put("version", ((Number) JsonPath.read(current, "$.version")).longValue());
        moved.put("sapb1BaseUrl", b1.baseUrl().replace("127.0.0.1", "localhost"));
        moved.put("sapb1CompanyDb", StubSapB1Server.COMPANY_DB);
        moved.put("sapb1Username", StubSapB1Server.USER);
        mockMvc.perform(asAdmin(put("/api/v1/order-connectors/" + erp.id), ADMIN_A, COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(moved)))
                .andExpect(status().isBadRequest());
        moved.put("sapb1BaseUrl", b1.baseUrl());
        moved.put("sapb1TlsSha256", "ab".repeat(32));
        mockMvc.perform(asAdmin(put("/api/v1/order-connectors/" + erp.id), ADMIN_A, COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(moved)))
                .andExpect(status().isBadRequest());
    }

    // --- tenancy and lifecycle ----------------------------------------------------------------------

    @Test
    @DisplayName("tenant isolation: another company sees none of these connectors, and its secret opens nothing here")
    void tenantIsolation() throws Exception {
        Connector shopA = connector(COMPANY_A, "JUMPSELLER", null);
        Connector shopB = connector(COMPANY_B, "JUMPSELLER", null);
        Connector erpA = connector(COMPANY_A, "SAP_B1", null);

        for (Connector mine : new Connector[] {shopA, erpA}) {
            mockMvc.perform(asAdmin(get("/api/v1/order-connectors/" + mine.id), ADMIN_B, COMPANY_B))
                    .andExpect(status().isNotFound());
            mockMvc.perform(asAdmin(post("/api/v1/order-connectors/" + mine.id + "/test"), ADMIN_B, COMPANY_B))
                    .andExpect(status().isNotFound());
        }
        mockMvc.perform(asAdmin(post("/api/v1/order-connectors/" + erpA.id + "/sync"), ADMIN_B, COMPANY_B))
                .andExpect(status().isNotFound());
        mockMvc.perform(asAdmin(get("/api/v1/order-connectors"), ADMIN_B, COMPANY_B))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id=='" + shopA.id + "' || @.id=='" + erpA.id + "')]", hasSize(0)));

        byte[] body = JSON.writeValueAsBytes(OrderConnectorIntegrationTest.fixture("jumpseller-order.json"));
        jumpseller(shopA, "order_created", body, shopB.secret).andExpect(status().isUnauthorized());
        assertThat(value("SELECT count(*) FROM tms.order_connector_event WHERE connector_id = '" + shopA.id + "'"))
                .isEqualTo("0");
    }

    @Test
    @DisplayName("a suspended organization: Jumpseller and Tiendanube webhooks are 423 with nothing read or stored; SAP B1 is not synced")
    void suspended() throws Exception {
        Connector shop = connector(COMPANY_A, "JUMPSELLER", null);
        String store = String.valueOf(4_600_000 + SEQUENCE.incrementAndGet());
        Connector nube = connector(COMPANY_A, "TIENDANUBE", store);
        Connector erp = connector(COMPANY_A, "SAP_B1", null);
        ObjectNode order = (ObjectNode) OrderConnectorIntegrationTest.fixture("tiendanube-order.json");
        order.put("store_id", store);
        tiendanube.put(store, order);
        int reads = tiendanube.requests.size();
        int logins = b1.logins.get();

        SUSPENDED.add(ORGANIZATION_A);
        jumpseller(shop, "order_created", JSON.writeValueAsBytes(OrderConnectorIntegrationTest.fixture("jumpseller-order.json")),
                shop.secret)
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.error").value("TENANT_SUSPENDED"));
        tiendanube(nube, webhook(store, "order/created", order.get("id").asLong()), nube.secret)
                .andExpect(status().isLocked());
        mockMvc.perform(asAdmin(post("/api/v1/order-connectors/" + erp.id + "/sync"), ADMIN_A, COMPANY_A))
                .andExpect(status().isLocked());
        SUSPENDED.clear();

        assertThat(tiendanube.requests).as("nothing is read for a suspended tenant").hasSize(reads);
        assertThat(b1.logins.get()).isEqualTo(logins);
        for (Connector connector : new Connector[] {shop, nube, erp}) {
            assertThat(value("SELECT count(*) FROM tms.order_connector_event WHERE connector_id = '" + connector.id + "'"))
                    .isEqualTo("0");
        }
    }

    // --- helpers -------------------------------------------------------------------------------------

    private record Connector(String id, String name, String externalSource, String webhookPath, String secret) {
    }

    /** @param storeId Tiendanube only: the store id; the stub is given the connector's token for it */
    private Connector connector(UUID company, String type, String storeId) throws Exception {
        UUID admin = company.equals(COMPANY_A) ? ADMIN_A : ADMIN_B;
        String origin = company.equals(COMPANY_A) ? originA : originB;
        String name = type + " " + SEQUENCE.incrementAndGet();
        String secret = "SAP_B1".equals(type) ? StubSapB1Server.PASSWORD
                : "whsec_" + UUID.randomUUID().toString().replace("-", "");
        ObjectNode request = JSON.createObjectNode();
        request.put("type", type);
        request.put("name", name);
        request.put("originId", origin);
        request.put("secret", secret);
        request.put("enabled", true);
        if ("TIENDANUBE".equals(type)) {
            String token = "tn_" + UUID.randomUUID().toString().replace("-", "");
            request.put("storeId", storeId);
            request.put("apiToken", token);
            tiendanube.tokens.put(storeId, token);
        }
        if ("SAP_B1".equals(type)) {
            request.put("sapb1BaseUrl", b1.baseUrl());
            request.put("sapb1CompanyDb", StubSapB1Server.COMPANY_DB);
            request.put("sapb1Username", StubSapB1Server.USER);
            request.put("sapb1Document", "ORDERS");
            request.put("sapb1WriteBack", true);
        }
        String response = mockMvc.perform(asAdmin(post("/api/v1/order-connectors"), admin, company)
                        .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.keyConfigured").value(true))
                .andReturn().getResponse().getContentAsString();
        assertThat(response).doesNotContain(secret);
        return new Connector(JsonPath.read(response, "$.id"), name, JsonPath.read(response, "$.externalSource"),
                JsonPath.read(response, "$.webhookPath"), secret);
    }

    private static byte[] webhook(String store, String event, long orderId) {
        return ("{\"store_id\":" + store + ",\"event\":\"" + event + "\",\"id\":" + orderId + "}")
                .getBytes(StandardCharsets.UTF_8);
    }

    private ResultActions jumpseller(Connector connector, String event, byte[] body, String hooksToken) throws Exception {
        return mockMvc.perform(post(connector.webhookPath).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Jumpseller-Event", event)
                .header("Jumpseller-Hmac-Sha256", WebhookSignature.sign(body, hooksToken)));
    }

    private ResultActions tiendanube(Connector connector, byte[] body, String appSecret) throws Exception {
        return mockMvc.perform(post(connector.webhookPath).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("x-linkedstore-hmac-sha256", WebhookSignature.signHex(body, appSecret)));
    }

    private static MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder builder, UUID admin, UUID company) {
        return builder.header("Authorization", "Bearer " + TestJwts.validFor(admin))
                .header(ApiHeaders.COMPANY_ID, company.toString());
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
