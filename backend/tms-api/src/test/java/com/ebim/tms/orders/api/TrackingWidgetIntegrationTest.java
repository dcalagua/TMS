package com.ebim.tms.orders.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.orders.domain.TrackingToken;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.api.ApiProblems;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.TenantOperationGate;
import com.ebim.tms.shared.security.TestJwts;
import com.jayway.jsonpath.JsonPath;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The tracking widget end to end on a real PostgreSQL (V86, ADR-029 addendum 2): the office sets it up, a
 * customer finds an order with its number and the consignee's last four digits, and the database and the
 * service hold the line - one 404 for every refusal, the per-order lockout, tenant isolation, a suspended
 * tenant answering nothing, a short-lived link the office's drawer does not list.
 *
 * <p>The in-memory per-address limits are lifted here (each test would otherwise starve the next); they are
 * exercised in {@code PublicTrackingSecurityTest} through the real filter chain without Docker.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest(properties = {
    "tms.tracking-widget.rate-limit.lookups-per-minute=10000",
    "tms.tracking-widget.rate-limit.misses-per-ten-minutes=10000",
    "tms.tracking-widget.rate-limit.lookups-per-key-per-minute=10000",
    "tms.tracking-widget.max-misses-per-order=3",
    "tms.tracking-widget.minimum-response-time=0ms",
    "tms.tracking-links.rate-limit.requests-per-minute=10000",
    "tms.tracking-links.rate-limit.misses-per-ten-minutes=10000",
    "tms.tracking-links.rate-limit.views-per-link-per-minute=10000"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TrackingWidgetIntegrationTest.Overrides.class)
class TrackingWidgetIntegrationTest {

    private static final String WIDGET = "/api/v1/tracking-widget";
    private static final String LOOKUP = "/api/v1/public/tracking/widget/%s/lookup";
    /** The TMS frontend, as application-test.yml lists it. */
    private static final String TMS_ORIGIN = "http://localhost:5173";
    private static final String SHOP = "https://shop.example.pe";

    private static final UUID ORG_A = UUID.fromString("86868686-0000-4000-8000-0000000000a1");
    private static final UUID ORG_B = UUID.fromString("86868686-0000-4000-8000-0000000000b1");
    private static final UUID COMPANY_A = UUID.fromString("86868686-0000-4000-8000-0000000000a2");
    private static final UUID COMPANY_B = UUID.fromString("86868686-0000-4000-8000-0000000000b2");
    private static final UUID ADMIN_A = UUID.fromString("86868686-0000-4000-8000-0000000000a3");
    private static final UUID ADMIN_B = UUID.fromString("86868686-0000-4000-8000-0000000000b3");
    private static final UUID VIEWER_A = UUID.fromString("86868686-0000-4000-8000-0000000000a4");

    private static final AtomicInteger SEQUENCE = new AtomicInteger();
    private static final AtomicInteger ADDRESS = new AtomicInteger(1);

    /** The companies the test gate reports as suspended (ADR-021). */
    static final Set<UUID> SUSPENDED = ConcurrentHashMap.newKeySet();

    private static String jdbcUrl;
    private static String originA;
    private static String destinationA;
    private static String originB;
    private static String destinationB;

    @Autowired
    private MockMvc mockMvc;

    @TestConfiguration(proxyBeanMethods = false)
    static class Overrides {
        @Bean
        @Primary
        JwtDecoder testJwtDecoder() {
            return TestJwts.decoder();
        }

        /** The lifecycle as the test sets it - the real one needs MasterAdmin's channel. */
        @Bean
        @Primary
        TenantOperationGate testTenantOperationGate() {
            return (CompanyScope scope) -> SUSPENDED.contains(scope.companyId())
                    ? Optional.of(new TenantOperationGate.Suspension("MANUAL", Instant.now()))
                    : Optional.empty();
        }
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_tracking_widget");
        seedFixture();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    private static void seedFixture() {
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%1$s', 'WG-ORG-A', 'Widget Org A'),
                                                                     ('%2$s', 'WG-ORG-B', 'Widget Org B');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%3$s', '%1$s', 'WG-A', 'Distribuidora Andina', 'America/Lima'),
                    ('%4$s', '%2$s', 'WG-B', 'Widget Company B', 'America/Lima');
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES
                    ('%5$s', 'wg.admin.a@example.invalid', 'WG Admin A'),
                    ('%6$s', 'wg.admin.b@example.invalid', 'WG Admin B'),
                    ('%7$s', 'wg.viewer.a@example.invalid', 'WG Viewer A');
                """.formatted(ORG_A, ORG_B, COMPANY_A, COMPANY_B, ADMIN_A, ADMIN_B, VIEWER_A));
        member("wg.admin.a@example.invalid", ORG_A, COMPANY_A, "COMPANY_ADMIN");
        member("wg.admin.b@example.invalid", ORG_B, COMPANY_B, "COMPANY_ADMIN");
        member("wg.viewer.a@example.invalid", ORG_A, COMPANY_A, "VIEWER");
        originA = insertLocation(COMPANY_A, "WG-A-ORIGIN", "Almacén Central", "ORIGIN");
        destinationA = insertLocation(COMPANY_A, "WG-A-DEST", "Tienda Miraflores", "DESTINATION");
        execute("UPDATE tms.location SET contact_name = 'María Quispe', contact_phone = '987 654 321',"
                + " address = 'Av. Larco 345' WHERE id = '" + destinationA + "'");
        originB = insertLocation(COMPANY_B, "WG-B-ORIGIN", "Almacén B", "ORIGIN");
        destinationB = insertLocation(COMPANY_B, "WG-B-DEST", "Tienda B", "DESTINATION");
        execute("UPDATE tms.location SET contact_phone = '987 654 321' WHERE id = '" + destinationB + "'");
    }

    @BeforeEach
    void reset() {
        SUSPENDED.clear();
    }

    // --- the office ----------------------------------------------------------------------------------

    @Test
    @DisplayName("the office sets the widget up: origins normalised, bad ones refused, a VIEWER cannot, B sees none of it")
    void officeConfiguresTheWidget() throws Exception {
        mockMvc.perform(as(VIEWER_A, COMPANY_A, put(WIDGET)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"allowedOrigins\":[]}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(asAdminA(put(WIDGET)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"allowedOrigins\":[\"http://shop.example.pe\"]}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(asAdminA(put(WIDGET)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"allowedOrigins\":[\"https://*.example.pe\"]}"))
                .andExpect(status().isBadRequest());

        String key = widgetKeyA();
        assertThat(key).matches("^wk_[A-Za-z0-9]{24}$");
        mockMvc.perform(as(VIEWER_A, COMPANY_A, get(WIDGET)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.widgetKey").value(key))
                .andExpect(jsonPath("$.allowedOrigins[0]").value(SHOP))
                .andExpect(jsonPath("$.allowedOrigins[1]").value("http://localhost:3000"))
                .andExpect(jsonPath("$.themeColor").value("#0A7D3B"));
        // B sees its own widget, if it has one, and never A's.
        assertThat(mockMvc.perform(as(ADMIN_B, COMPANY_B, get(WIDGET))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).doesNotContain(key);
        assertThat(countAs(COMPANY_B, "SELECT count(*) FROM tms.tracking_widget WHERE company_id = '" + COMPANY_A
                + "'")).isZero();
        assertThat(countAs(COMPANY_A, "SELECT count(*) FROM tms.tracking_widget")).isEqualTo(1);
    }

    // --- finding an order ----------------------------------------------------------------------------

    @Test
    @DisplayName("an order number (or the shipper's reference) and the last four digits give a short-lived link "
            + "and the same minimal view as a tracking link")
    void lookupFindsTheOrder() throws Exception {
        String key = widgetKeyA();
        Order order = order(COMPANY_A, originA, destinationA);

        MvcResult found = mockMvc.perform(lookup(key, order.number().toLowerCase(Locale.ROOT), "4321", null)
                        .header(HttpHeaders.ORIGIN, SHOP))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, SHOP))
                .andExpect(jsonPath("$.tracking.orderNumber").value(order.number()))
                .andExpect(jsonPath("$.tracking.destinationName").value("Tienda Miraflores"))
                .andExpect(jsonPath("$.tracking.companyName").value("Distribuidora Andina"))
                .andReturn();
        String body = found.getResponse().getContentAsString();
        // The consignee phone in any of its spellings; not a bare "987", which the random token,
        // reference and timestamps of a passing answer contain now and then.
        assertThat(body).doesNotContain("987 654 321").doesNotContain("987654321").doesNotContain("654 321")
                .doesNotContain("Larco").doesNotContain(order.id()).doesNotContain(destinationA);
        String token = JsonPath.read(body, "$.trackingToken");
        assertThat(token).hasSize(TrackingToken.LENGTH);
        assertThat((String) JsonPath.read(body, "$.trackingPath")).isEqualTo("/t/" + token);

        // The token is a tracking link like any other, minutes long, issued by nobody.
        mockMvc.perform(get("/api/v1/public/tracking/" + token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.orderNumber").value(order.number()));
        assertThat(queryString("SELECT issued_for || '/' || coalesce(created_by::text, 'none') || '/' ||"
                + " (expires_at <= now() + interval '31 minutes') FROM tms.tracking_link WHERE token_hash = '"
                + TrackingToken.hashOf(token) + "'")).isEqualTo("WIDGET/none/true");
        // ... and not one the office's drawer lists.
        mockMvc.perform(asAdminA(get("/api/v1/orders/" + order.id() + "/tracking-links")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        // Framed on the shop (the widget page reports its parent), by the shipper's own reference.
        mockMvc.perform(lookup(key, order.reference(), "4321", SHOP).header(HttpHeaders.ORIGIN, TMS_ORIGIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tracking.orderNumber").value(order.number()));

        // The consignee named for the order wins over the destination's contact.
        mockMvc.perform(asAdminA(put("/api/v1/customer-notifications/orders/" + order.id() + "/contact"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"+51 999 111 222\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(lookup(key, order.number(), "4321", null)).andExpect(status().isNotFound());
        mockMvc.perform(lookup(key, order.number(), "1222", null)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("every refusal is the same 404: wrong digits, unknown order, unknown or malformed key, bad input, "
            + "an origin not on the list, a disabled widget")
    void everyRefusalIsTheSame404() throws Exception {
        String key = widgetKeyA();
        Order order = order(COMPANY_A, originA, destinationA);
        String disabledB = widgetKey(ADMIN_B, COMPANY_B, false, List.of());

        List<MockHttpServletRequestBuilder> refusals = new ArrayList<>(List.of(
                lookup(key, order.number(), "0000", null),
                lookup(key, "TO-DOES-NOT-EXIST", "4321", null),
                lookup("wk_" + "A".repeat(24), order.number(), "4321", null),
                lookup("not-a-key", order.number(), "4321", null),
                lookup(key, order.number(), "43a1", null),
                lookup(key, order.number(), "54321", null),
                lookup(key, "", "4321", null),
                lookup(key, order.number(), "4321", "https://evil.example.com"),
                lookup(disabledB, order.number(), "4321", null),
                at(post(LOOKUP.formatted(key)).contentType(MediaType.APPLICATION_JSON).content("{}"))));
        String detail = null;
        for (MockHttpServletRequestBuilder refusal : refusals) {
            String body = mockMvc.perform(refusal).andExpect(status().isNotFound())
                    .andReturn().getResponse().getContentAsString();
            String thisDetail = JsonPath.read(body, "$.detail");
            if (detail == null) {
                detail = thisDetail;
            }
            assertThat(thisDetail).isEqualTo(detail);
            // The members every problem carries are random (instant, correlation id, the key in the
            // path) and may spell "4321" by chance; the rest of the document must not echo it.
            String echoed = JsonPath.parse(body).delete("$." + ApiProblems.TIMESTAMP)
                    .delete("$." + ApiProblems.CORRELATION_ID).delete("$.instance").jsonString();
            assertThat(echoed).doesNotContain(order.id()).doesNotContain("locked").doesNotContain("4321");
        }
        // A browser on a site not on the list does not even get past CORS.
        mockMvc.perform(options(LOOKUP.formatted(key)).header(HttpHeaders.ORIGIN, "https://evil.example.com")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isForbidden());
        mockMvc.perform(options(LOOKUP.formatted(key)).header(HttpHeaders.ORIGIN, SHOP)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, SHOP));
        // No other verb on the route.
        mockMvc.perform(at(get(LOOKUP.formatted(key)))).andExpect(status().isNotFound());
    }

    // --- brute force -----------------------------------------------------------------------------------

    @Test
    @DisplayName("three wrong values for one order - from three addresses - lock it: the right digits then find "
            + "nothing until the lock ends; another order is untouched")
    void lockoutPerOrder() throws Exception {
        String key = widgetKeyA();
        Order target = order(COMPANY_A, originA, destinationA);
        Order other = order(COMPANY_A, originA, destinationA);

        for (String wrong : List.of("1111", "2222", "3333")) {
            mockMvc.perform(lookup(key, target.number(), wrong, null)).andExpect(status().isNotFound());
        }
        assertThat(queryString("SELECT misses || '/' || (locked_until > now()) FROM tms.tracking_widget_lockout"
                + " WHERE order_id = '" + target.id() + "'")).isEqualTo("3/true");
        mockMvc.perform(lookup(key, target.number(), "4321", null)).andExpect(status().isNotFound());
        assertThat(count("SELECT count(*) FROM tms.tracking_link WHERE order_id = '" + target.id() + "'")).isZero();
        mockMvc.perform(lookup(key, other.number(), "4321", null)).andExpect(status().isOk());

        // The lock lapses; a right answer then works and clears the count.
        execute("UPDATE tms.tracking_widget_lockout SET locked_until = now() - interval '1 second',"
                + " window_started_at = now() - interval '2 days' WHERE order_id = '" + target.id() + "'");
        mockMvc.perform(lookup(key, target.number(), "4321", null)).andExpect(status().isOk());
        assertThat(count("SELECT misses FROM tms.tracking_widget_lockout WHERE order_id = '" + target.id() + "'"))
                .isZero();
    }

    // --- tenants ----------------------------------------------------------------------------------------

    @Test
    @DisplayName("tenant isolation: B's widget never finds A's order, and RLS keeps A's widget and lockouts from B")
    void tenantIsolation() throws Exception {
        widgetKeyA();
        String keyB = widgetKey(ADMIN_B, COMPANY_B, true, List.of(SHOP));
        Order orderA = order(COMPANY_A, originA, destinationA);
        Order orderB = order(COMPANY_B, originB, destinationB);

        mockMvc.perform(lookup(keyB, orderA.number(), "4321", null)).andExpect(status().isNotFound());
        mockMvc.perform(lookup(keyB, orderA.reference(), "4321", null)).andExpect(status().isNotFound());
        mockMvc.perform(lookup(keyB, orderB.number(), "4321", null)).andExpect(status().isOk());
        // B's miss on A's number counted nothing against A's order.
        assertThat(count("SELECT count(*) FROM tms.tracking_widget_lockout WHERE order_id = '" + orderA.id() + "'"))
                .isZero();

        mockMvc.perform(lookup(widgetKeyA(), orderA.number(), "9999", null)).andExpect(status().isNotFound());
        String lockoutOfA = "SELECT count(*) FROM tms.tracking_widget_lockout WHERE order_id = '" + orderA.id() + "'";
        assertThat(countAs(COMPANY_A, lockoutOfA)).isEqualTo(1);
        assertThat(countAs(COMPANY_B, lockoutOfA)).isZero();
        assertThat(countAs(COMPANY_B, "SELECT count(*) FROM tms.tracking_widget WHERE company_id = '" + COMPANY_A
                + "'")).isZero();
    }

    @Test
    @DisplayName("a suspended tenant (ADR-021) answers the same 404 and issues no link; reactivated, it answers again")
    void suspendedTenant() throws Exception {
        String key = widgetKeyA();
        Order order = order(COMPANY_A, originA, destinationA);

        SUSPENDED.add(COMPANY_A);
        mockMvc.perform(lookup(key, order.number(), "4321", null)).andExpect(status().isNotFound());
        assertThat(count("SELECT count(*) FROM tms.tracking_link WHERE order_id = '" + order.id() + "'")).isZero();
        assertThat(count("SELECT count(*) FROM tms.tracking_widget_lockout WHERE order_id = '" + order.id() + "'"))
                .isZero();

        SUSPENDED.clear();
        mockMvc.perform(lookup(key, order.number(), "4321", null)).andExpect(status().isOk());
    }

    // --- helpers -----------------------------------------------------------------------------------------

    private record Order(String id, String number, String reference) {
    }

    /** Company A's widget: on, the shop and a local test site, a green. Idempotent. */
    private String widgetKeyA() throws Exception {
        return widgetKey(ADMIN_A, COMPANY_A, true, List.of("https://Shop.Example.pe/", "http://localhost:3000"));
    }

    private String widgetKey(UUID admin, UUID company, boolean enabled, List<String> origins) throws Exception {
        String list = String.join(",", origins.stream().map(origin -> "\"" + origin + "\"").toList());
        String body = mockMvc.perform(as(admin, company, put(WIDGET)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":" + enabled + ",\"allowedOrigins\":[" + list
                                + "],\"themeColor\":\"#0A7D3B\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.widgetKey");
    }

    private static MockHttpServletRequestBuilder lookup(String key, String number, String verification,
            String embedOrigin) {
        String body = "{\"orderNumber\":\"" + number + "\",\"verification\":\"" + verification + "\""
                + (embedOrigin == null ? "" : ",\"embedOrigin\":\"" + embedOrigin + "\"") + "}";
        return at(post(LOOKUP.formatted(key)).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** Every lookup from an address of its own, so no in-memory window is shared between them. */
    private static MockHttpServletRequestBuilder at(MockHttpServletRequestBuilder builder) {
        int n = ADDRESS.getAndIncrement();
        String address = "198.51." + (n / 250) + "." + (n % 250);
        return builder.with(request -> {
            request.setRemoteAddr(address);
            return request;
        });
    }

    private MockHttpServletRequestBuilder asAdminA(MockHttpServletRequestBuilder builder) {
        return as(ADMIN_A, COMPANY_A, builder);
    }

    private static MockHttpServletRequestBuilder as(UUID authUser, UUID company, MockHttpServletRequestBuilder builder) {
        return builder.header("Authorization", "Bearer " + TestJwts.validFor(authUser))
                .header(ApiHeaders.COMPANY_ID, company.toString());
    }

    private static Order order(UUID company, String origin, String destination) {
        String id = UUID.randomUUID().toString();
        String number = "TO-WG-" + String.format(Locale.ROOT, "%06d", SEQUENCE.incrementAndGet());
        String reference = "PED-" + id.substring(0, 8).toUpperCase(Locale.ROOT);
        execute("INSERT INTO tms.transport_order (id, company_id, order_number, origin_id, destination_id,"
                + " service_date, status, external_source, external_reference, total_weight_kg, total_volume_m3,"
                + " total_pallets) VALUES ('" + id + "', '" + company + "', '" + number + "', '" + origin + "', '"
                + destination + "', '" + LocalDate.of(2026, 11, 30) + "', 'READY_FOR_PLANNING', 'ERP', '"
                + reference + "', 100, 1, 1)");
        return new Order(id, number, reference);
    }

    private static void member(String email, UUID organization, UUID company, String role) {
        execute("""
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%2$s', '%3$s' FROM tms.app_user WHERE email = '%1$s';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = '%1$s'
                JOIN tms.role r ON r.code = '%4$s'
                WHERE m.company_id = '%3$s';
                """.formatted(email, organization, company, role));
    }

    private static String insertLocation(UUID company, String code, String name, String role) {
        String id = insertReturningId("INSERT INTO tms.location (company_id, code, name) VALUES ('" + company
                + "', '" + code + "', '" + name + "')");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + id + "', '" + role + "')");
        return id;
    }

    /** A statement as {@code tms_app} bound to one company, like a request. */
    private static long countAs(UUID company, String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl); var statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            statement.execute("SELECT set_config('tms.company_id', '" + company + "', true),"
                    + " set_config('tms.carrier_id', '', true)");
            statement.execute("SET LOCAL ROLE tms_app");
            try (var rs = statement.executeQuery(sql)) {
                rs.next();
                long value = rs.getLong(1);
                connection.rollback();
                return value;
            }
        } catch (SQLException failed) {
            throw new IllegalStateException("could not query as tms_app", failed);
        }
    }

    private static long count(String sql) {
        return Long.parseLong(queryString(sql));
    }

    private static String insertReturningId(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl);
                var statement = connection.createStatement();
                var resultSet = statement.executeQuery(sql + " RETURNING id")) {
            resultSet.next();
            return resultSet.getString(1);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not seed a tracking-widget fixture", failed);
        }
    }

    private static String queryString(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl);
                var statement = connection.createStatement();
                var resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getString(1);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not read the tracking-widget fixture", failed);
        }
    }

    private static void execute(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl); var statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not seed the tracking-widget fixture", failed);
        }
    }
}
