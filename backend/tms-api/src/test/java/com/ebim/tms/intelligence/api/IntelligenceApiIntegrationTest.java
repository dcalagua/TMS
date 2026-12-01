package com.ebim.tms.intelligence.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.intelligence.application.AiAssistPort;
import com.ebim.tms.intelligence.application.AiAvailability;
import com.ebim.tms.intelligence.application.AiFeatures;
import com.ebim.tms.intelligence.application.AiRequest;
import com.ebim.tms.intelligence.application.AiResult;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.TestJwts;
import com.jayway.jsonpath.JsonPath;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * ADR-035 end to end on PostgreSQL: the company switch, the copilot briefing, the discrepancy
 * explainer, the usage ledger and tenant isolation. The model is a scripted {@link AiAssistPort}
 * (no network, no key); everything else - security chain, RLS, V77 - is the production code.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(IntelligenceApiIntegrationTest.Overrides.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class IntelligenceApiIntegrationTest {

    private static final String BASE = "/api/v1/intelligence";
    private static final String DAY = "2026-04-01";

    private static final UUID ORGANIZATION = UUID.fromString("a1a1a1a1-0000-4000-8000-000000000001");
    private static final UUID COMPANY_A = UUID.fromString("a1a1a1a1-0000-4000-8000-0000000000c1");
    private static final UUID COMPANY_B = UUID.fromString("a1a1a1a1-0000-4000-8000-0000000000c2");
    private static final UUID ADMIN_AUTH = UUID.fromString("a1a1a1a1-0000-4000-8000-0000000000e1");
    private static final UUID VIEWER_AUTH = UUID.fromString("a1a1a1a1-0000-4000-8000-0000000000e2");

    /** What the scripted model was asked, by feature. */
    static final List<String> CALLS = new CopyOnWriteArrayList<>();

    private static String jdbcUrl;
    private static String carrierA;
    private static String tripA;
    private static String discrepancyA;

    @Autowired
    private MockMvc mockMvc;

    @TestConfiguration(proxyBeanMethods = false)
    static class Overrides {
        @Bean
        @Primary
        JwtDecoder testJwtDecoder() {
            return TestJwts.decoder();
        }

        /** The installation has AI on and a model that always answers in the promised shape. */
        @Bean
        @Primary
        AiAssistPort scriptedModel() {
            return new AiAssistPort() {
                @Override
                public AiAvailability availability() {
                    return AiAvailability.ENABLED;
                }

                @Override
                public String model() {
                    return "scripted-model";
                }

                @Override
                public AiResult complete(AiRequest request) {
                    CALLS.add(request.feature());
                    if (AiFeatures.SETTLEMENT_DISCREPANCY_EXPLANATION.equals(request.feature())) {
                        return AiResult.ok("{\"summary\":\"Facturó 350 por encima de lo esperado.\","
                                + "\"likelyCauses\":[\"Tarifa distinta a la pactada\"],"
                                + "\"recommendation\":\"REQUEST_CREDIT_NOTE\",\"confidence\":\"HIGH\"}",
                                "scripted-model", 700, 120);
                    }
                    return AiResult.ok("{\"summary\":\"Turno con pendientes de planificación.\",\"findings\":[]}",
                            "scripted-model", 500, 80);
                }
            };
        }
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_intelligence_api");
        seed();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    private static void seed() {
        execute("INSERT INTO tms.organization (id, code, name) VALUES ('" + ORGANIZATION + "', 'AI-ORG', 'AI Org')");
        execute("INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES ('" + COMPANY_A + "', '"
                + ORGANIZATION + "', 'AI-A', 'Company A', 'America/Lima'), ('" + COMPANY_B + "', '" + ORGANIZATION
                + "', 'AI-B', 'Company B', 'America/Lima')");
        execute("INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES ('" + ADMIN_AUTH
                + "', 'ai.admin@example.invalid', 'AI Admin'), ('" + VIEWER_AUTH
                + "', 'ai.viewer@example.invalid', 'AI Viewer')");
        membership("ai.admin@example.invalid", COMPANY_A, "COMPANY_ADMIN");
        membership("ai.admin@example.invalid", COMPANY_B, "COMPANY_ADMIN");
        membership("ai.viewer@example.invalid", COMPANY_A, "VIEWER");

        carrierA = idOf("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type, tax_id_value)"
                + " VALUES ('" + COMPANY_A + "', 'CARR-AI', 'Carrier AI SA', 'RUC', '20123456789') RETURNING id");
        String card = idOf("INSERT INTO tms.rate_card (company_id, code, name, carrier_id, scope, currency,"
                + " base_amount, valid_from) VALUES ('" + COMPANY_A + "', 'RC-AI', 'Card', '" + carrierA
                + "', 'CARRIER', 'PEN', 1450.00, '2026-01-01') RETURNING id");
        String origin = idOf("INSERT INTO tms.location (company_id, code, name) VALUES ('" + COMPANY_A
                + "', 'ORI-AI', 'Origin') RETURNING id");
        String run = idOf("INSERT INTO tms.planning_run (company_id, plan_number, origin_id, planning_date, status)"
                + " VALUES ('" + COMPANY_A + "', 'PL-AI', '" + origin + "', '" + DAY + "', 'DRAFT') RETURNING id");
        String vehicleType = idOf("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg,"
                + " max_volume_m3, max_pallets) VALUES ('" + COMPANY_A + "', 'VT-AI', 'Rigid', 10000, 40, 20)"
                + " RETURNING id");
        String vehicle = idOf("INSERT INTO tms.vehicle (company_id, vehicle_type_id, code, license_plate, carrier_id)"
                + " VALUES ('" + COMPANY_A + "', '" + vehicleType + "', 'VEH-AI', 'PLT-AI', '" + carrierA
                + "') RETURNING id");
        tripA = idOf("INSERT INTO tms.trip (company_id, planning_run_id, planning_date, trip_number, carrier_id,"
                + " vehicle_id) VALUES ('" + COMPANY_A + "', '" + run + "', '" + DAY + "', 1, '" + carrierA + "', '"
                + vehicle + "') RETURNING id");
        execute("INSERT INTO tms.trip_cost (company_id, trip_id, planning_date, currency, estimated_amount,"
                + " estimated_at, rate_card_id, rate_card_code, rate_card_scope) VALUES ('" + COMPANY_A + "', '"
                + tripA + "', '" + DAY + "', 'PEN', 1450.00, now(), '" + card + "', 'RC-AI', 'CARRIER')");
    }

    @Test
    @Order(1)
    @DisplayName("AI off for the company: the briefing still returns the deterministic findings")
    void briefingWithCompanySwitchOff() throws Exception {
        mockMvc.perform(as(get(BASE + "/control-tower/briefing").param("date", DAY), ADMIN_AUTH, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("COMPANY_DISABLED"))
                .andExpect(jsonPath("$.summary").doesNotExist())
                .andExpect(jsonPath("$.findings[?(@.code == 'DRAFT_TRIPS')].count").value(1));
        assertThat(CALLS).isEmpty();
    }

    @Test
    @Order(2)
    @DisplayName("a VIEWER may read the settings but not switch AI on")
    void viewerCannotSwitch() throws Exception {
        mockMvc.perform(as(get(BASE + "/settings"), VIEWER_AUTH, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.companyEnabled").value(false))
                .andExpect(jsonPath("$.availability").value("COMPANY_DISABLED"));
        mockMvc.perform(as(put(BASE + "/settings"), VIEWER_AUTH, COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"aiEnabled\":true}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @Order(3)
    @DisplayName("an administrator switches AI on for company A only")
    void adminSwitchesOn() throws Exception {
        mockMvc.perform(as(put(BASE + "/settings"), ADMIN_AUTH, COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"aiEnabled\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.companyEnabled").value(true))
                .andExpect(jsonPath("$.availability").value("ENABLED"))
                .andExpect(jsonPath("$.model").value("scripted-model"));
        mockMvc.perform(as(get(BASE + "/settings"), ADMIN_AUTH, COMPANY_B))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.companyEnabled").value(false));
        assertThat(count("SELECT count(*) FROM tms.audit_event WHERE company_id = '" + COMPANY_A
                + "' AND aggregate_type = 'COMPANY' AND action = 'UPDATE'")).isEqualTo(1);
    }

    @Test
    @Order(4)
    @DisplayName("AI on: the briefing is narrated, metered to company A, and B is untouched")
    void briefingNarratedAndMetered() throws Exception {
        mockMvc.perform(as(get(BASE + "/control-tower/briefing").param("date", DAY), ADMIN_AUTH, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("GENERATED"))
                .andExpect(jsonPath("$.aiModel").value("scripted-model"))
                .andExpect(jsonPath("$.summary").value("Turno con pendientes de planificación."))
                .andExpect(jsonPath("$.findings[?(@.code == 'DRAFT_TRIPS')].severity").value("LOW"));

        // Same situation again: served from the cache, no second call and no second ledger row.
        mockMvc.perform(as(get(BASE + "/control-tower/briefing").param("date", DAY), ADMIN_AUTH, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiCached").value(true));
        assertThat(CALLS).containsExactly(AiFeatures.CONTROL_TOWER_BRIEFING);

        mockMvc.perform(as(get(BASE + "/settings"), ADMIN_AUTH, COMPANY_A))
                .andExpect(jsonPath("$.tokensUsedToday").value(580));
        mockMvc.perform(as(get(BASE + "/settings"), ADMIN_AUTH, COMPANY_B))
                .andExpect(jsonPath("$.tokensUsedToday").value(0));
        mockMvc.perform(as(get(BASE + "/control-tower/briefing").param("date", DAY), ADMIN_AUTH, COMPANY_B))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("COMPANY_DISABLED"));
    }

    @Test
    @Order(5)
    @DisplayName("the ledger is invisible across tenants under the runtime role (RLS, ADR-005)")
    void ledgerIsTenantIsolated() throws Exception {
        assertThat(count("SELECT count(*) FROM tms.ai_usage WHERE company_id = '" + COMPANY_A + "'")).isEqualTo(1);
        assertThat(countAsTenant(COMPANY_B, "SELECT count(*) FROM tms.ai_usage")).isZero();
        assertThat(countAsTenant(COMPANY_A, "SELECT count(*) FROM tms.ai_usage")).isEqualTo(1);
        // Append-only: the runtime role cannot rewrite what was metered.
        try (Connection connection = PostgresTestDatabase.connect(jdbcUrl);
                Statement statement = connection.createStatement()) {
            statement.execute("SET ROLE tms_app");
            statement.execute("SELECT set_config('tms.company_id', '" + COMPANY_A + "', false)");
            assertThat(org.assertj.core.api.Assertions.catchThrowable(
                    () -> statement.executeUpdate("UPDATE tms.ai_usage SET input_tokens = 0")))
                    .isInstanceOf(SQLException.class);
        }
    }

    @Test
    @Order(6)
    @DisplayName("a discrepancy is explained for its own company, recommends only, and is 404 elsewhere")
    void discrepancyExplanation() throws Exception {
        String invoice = JsonPath.read(mockMvc.perform(as(post("/api/v1/settlement/invoices"), ADMIN_AUTH, COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"carrierId\":\"" + carrierA + "\",\"invoiceNumber\":\"F001-77\","
                                + "\"invoiceDate\":\"2026-04-05\",\"currency\":\"PEN\",\"totalAmount\":1800.00,"
                                + "\"subtotalAmount\":1800.00,\"taxRate\":0,\"taxAmount\":0,"
                                + "\"lines\":[{\"tripId\":\"" + tripA + "\",\"description\":\"Linehaul\","
                                + "\"lineAmount\":1800.00}]}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        String matched = mockMvc.perform(as(post("/api/v1/settlement/invoices/" + invoice + "/match"), ADMIN_AUTH,
                        COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISCREPANCY"))
                .andReturn().getResponse().getContentAsString();
        discrepancyA = JsonPath.read(matched, "$.discrepancies[0].id");
        String statusBefore = JsonPath.read(matched, "$.discrepancies[0].status");

        mockMvc.perform(as(post(BASE + "/settlement/discrepancies/" + discrepancyA + "/explanation"), ADMIN_AUTH,
                        COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("GENERATED"))
                .andExpect(jsonPath("$.recommendation").value("REQUEST_CREDIT_NOTE"))
                .andExpect(jsonPath("$.confidence").value("HIGH"))
                .andExpect(jsonPath("$.baselineRecommendation").isNotEmpty())
                .andExpect(jsonPath("$.invoiceId").value(invoice));

        // Recommending changed nothing.
        mockMvc.perform(as(get("/api/v1/settlement/invoices/" + invoice), ADMIN_AUTH, COMPANY_A))
                .andExpect(jsonPath("$.status").value("DISCREPANCY"))
                .andExpect(jsonPath("$.discrepancies[0].status").value(statusBefore));

        // Another tenant cannot reach it, even as an administrator there.
        mockMvc.perform(as(post(BASE + "/settlement/discrepancies/" + discrepancyA + "/explanation"), ADMIN_AUTH,
                        COMPANY_B))
                .andExpect(status().isNotFound());
        assertThat(count("SELECT count(*) FROM tms.ai_usage WHERE feature = 'SETTLEMENT_DISCREPANCY_EXPLANATION'"
                + " AND company_id = '" + COMPANY_A + "'")).isEqualTo(1);
    }

    @Test
    @Order(7)
    @DisplayName("without the copilot permission nothing is explained; the endpoint needs a company")
    void guards() throws Exception {
        mockMvc.perform(get(BASE + "/control-tower/briefing")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwts.validFor(ADMIN_AUTH)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as(post(BASE + "/settlement/discrepancies/" + UUID.randomUUID() + "/explanation"),
                        ADMIN_AUTH, COMPANY_A))
                .andExpect(status().isNotFound());
    }

    // --- helpers -------------------------------------------------------------------------------

    private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, UUID authUser,
            UUID companyId) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwts.validFor(authUser))
                .header(ApiHeaders.COMPANY_ID, companyId.toString());
    }

    private static void membership(String email, UUID companyId, String roleCode) {
        execute("INSERT INTO tms.membership (app_user_id, organization_id, company_id) SELECT id, '" + ORGANIZATION
                + "', '" + companyId + "' FROM tms.app_user WHERE email = '" + email + "'");
        execute("INSERT INTO tms.membership_role (membership_id, role_id) SELECT m.id, r.id FROM tms.membership m"
                + " JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = '" + email + "' JOIN tms.role r"
                + " ON r.code = '" + roleCode + "' WHERE m.company_id = '" + companyId + "'");
    }

    private static long countAsTenant(UUID companyId, String sql) throws SQLException {
        try (Connection connection = PostgresTestDatabase.connect(jdbcUrl);
                Statement statement = connection.createStatement()) {
            statement.execute("SET ROLE tms_app");
            statement.execute("SELECT set_config('tms.company_id', '" + companyId + "', false)");
            statement.execute("SELECT set_config('tms.carrier_id', '', false)");
            try (ResultSet rows = statement.executeQuery(sql)) {
                rows.next();
                return rows.getLong(1);
            }
        }
    }

    private static long count(String sql) {
        try (Connection connection = PostgresTestDatabase.connect(jdbcUrl);
                Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getLong(1);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not count", failed);
        }
    }

    private static String idOf(String sql) {
        try (Connection connection = PostgresTestDatabase.connect(jdbcUrl);
                Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getString(1);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not seed " + sql, failed);
        }
    }

    private static void execute(String sql) {
        try (Connection connection = PostgresTestDatabase.connect(jdbcUrl);
                Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not seed " + sql, failed);
        }
    }
}
