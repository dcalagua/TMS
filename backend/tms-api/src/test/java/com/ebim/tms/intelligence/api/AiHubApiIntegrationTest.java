package com.ebim.tms.intelligence.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.TestJwts;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Assumptions;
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
 * The AI hub end to end on PostgreSQL (ADR-035 addendum "AI hub", V92): «Valor generado» computed from
 * V78's optimised trips, V73's emission factors and the V77 ledger; the assumptions stored per company
 * and invisible to another; the hub's capability usage; and the proactive sweep, which rings the bell
 * once per trip, type and day however often it runs - and never writes a customer message.
 *
 * <p>Company A: three optimised trips (100 -> 80 km each, a vehicle type of 0.8 kg CO2e/km), one
 * resequenced by hand and one cancelled (neither counts); two document readings and one order reading
 * that worked, one that failed. Company B: one optimised trip, 200 -> 150 km.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(AiHubApiIntegrationTest.Overrides.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AiHubApiIntegrationTest {

    private static final String BASE = "/api/v1/intelligence";
    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final LocalDate TODAY = LocalDate.now(LIMA);
    private static final LocalDate FROM = TODAY.minusDays(20);

    private static final UUID ORGANIZATION = UUID.fromString("e2e2e2e2-0000-4000-8000-000000000001");
    private static final UUID COMPANY_A = UUID.fromString("e2e2e2e2-0000-4000-8000-0000000000c1");
    private static final UUID COMPANY_B = UUID.fromString("e2e2e2e2-0000-4000-8000-0000000000c2");
    private static final UUID ADMIN_AUTH = UUID.fromString("e2e2e2e2-0000-4000-8000-0000000000e1");
    private static final UUID VIEWER_AUTH = UUID.fromString("e2e2e2e2-0000-4000-8000-0000000000e2");

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private static String jdbcUrl;
    private static String adminUserId;
    private static String lateTrip;
    private static boolean lateTripSeeded;

    @Autowired
    private MockMvc mockMvc;

    @TestConfiguration(proxyBeanMethods = false)
    static class Overrides {
        @Bean
        @Primary
        JwtDecoder testJwtDecoder() {
            return TestJwts.decoder();
        }
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_ai_hub_api");
        seed();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    private static void seed() {
        execute("INSERT INTO tms.organization (id, code, name) VALUES ('" + ORGANIZATION + "', 'HUB-ORG', 'Hub Org')");
        execute("INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES ('" + COMPANY_A + "', '"
                + ORGANIZATION + "', 'HUB-A', 'Company A', 'America/Lima'), ('" + COMPANY_B + "', '" + ORGANIZATION
                + "', 'HUB-B', 'Company B', 'America/Lima')");
        execute("INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES ('" + ADMIN_AUTH
                + "', 'hub.admin@example.invalid', 'Hub Admin'), ('" + VIEWER_AUTH
                + "', 'hub.viewer@example.invalid', 'Hub Viewer')");
        adminUserId = scalar("SELECT id FROM tms.app_user WHERE email = 'hub.admin@example.invalid'");
        membership("hub.admin@example.invalid", COMPANY_A, "COMPANY_ADMIN");
        membership("hub.admin@example.invalid", COMPANY_B, "COMPANY_ADMIN");
        membership("hub.viewer@example.invalid", COMPANY_A, "VIEWER");

        String carrierA = carrier(COMPANY_A, "HCA", "Hub Carrier A");
        String vehicleA = vehicle(COMPANY_A, carrierA, "0.8");
        for (int i = 0; i < 3; i++) {
            optimised(trip(COMPANY_A, carrierA, vehicleA, TODAY.minusDays(3 + i), "CONFIRMED"), "OPTIMIZED", "100", "80");
        }
        optimised(trip(COMPANY_A, carrierA, vehicleA, TODAY.minusDays(6), "CONFIRMED"), "MANUAL", "100", "50");
        String cancelled = trip(COMPANY_A, carrierA, vehicleA, TODAY.minusDays(7), "CONFIRMED");
        optimised(cancelled, "OPTIMIZED", "500", "100");
        execute("UPDATE tms.trip SET status = 'CANCELLED', cancelled_at = now(), cancelled_by = '" + adminUserId
                + "', cancel_reason = 'test' WHERE id = '" + cancelled + "'");

        String carrierB = carrier(COMPANY_B, "HCB", "Hub Carrier B");
        optimised(trip(COMPANY_B, carrierB, vehicle(COMPANY_B, carrierB, null), TODAY.minusDays(2), "CONFIRMED"),
                "OPTIMIZED", "200", "150");

        execute("INSERT INTO tms.ai_usage (company_id, feature, model, input_tokens, output_tokens, outcome) VALUES"
                + " ('" + COMPANY_A + "', 'DOCUMENT_READER', 'claude-opus-5-5', 1000, 200, 'OK'),"
                + " ('" + COMPANY_A + "', 'DOCUMENT_READER', 'claude-opus-5-5', 1500, 300, 'OK'),"
                + " ('" + COMPANY_A + "', 'ORDER_INTAKE', 'claude-opus-5-5', 800, 100, 'OK'),"
                + " ('" + COMPANY_A + "', 'ORDER_INTAKE', 'claude-opus-5-5', 0, 0, 'FAILED'),"
                + " ('" + COMPANY_B + "', 'DOCUMENT_READER', 'claude-opus-5-5', 9000, 900, 'OK')");

        // A trip on the road today whose stop's window closed two hours ago and whose ETA is past it:
        // CRITICAL for the copilot (STOPS_PAST_WINDOW >= 60 min) and HIGH for the delay rule.
        LocalTime now = LocalTime.now(LIMA).truncatedTo(ChronoUnit.MINUTES);
        if (now.isAfter(LocalTime.of(3, 0))) {
            LocalTime windowEnd = now.minusHours(2);
            String destination = location(COMPANY_A, "LATE-DEST");
            lateTrip = trip(COMPANY_A, carrierA, vehicleA, TODAY, "IN_TRANSIT");
            String eta = "'" + TODAY + "T" + windowEnd.plusMinutes(30) + ":00-05:00'";
            execute("INSERT INTO tms.trip_stop (company_id, trip_id, destination_id, sequence, service_window_start,"
                    + " service_window_end, execution_status, eta_arrival_at, eta_departure_at, eta_source,"
                    + " eta_calculated_at) VALUES ('" + COMPANY_A + "', '" + lateTrip + "', '" + destination
                    + "', 1, '00:00', '" + windowEnd + "', 'PENDING', " + eta + ", " + eta
                    + "::timestamptz + interval '10 minutes', 'MEASURED_ROUTE', " + eta + ")");
            lateTripSeeded = true;
        }
    }

    @Test
    @Order(1)
    @DisplayName("value: 60 km saved from the three optimised trips, 48 kg CO2e, readings from the ledger; no cost per km yet")
    void valueBeforeAssumptions() throws Exception {
        mockMvc.perform(as(get(BASE + "/value").param("from", FROM.toString()).param("to", TODAY.toString()),
                        ADMIN_AUTH, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("PEN"))
                .andExpect(jsonPath("$.bucketing").value("WEEK"))
                .andExpect(jsonPath("$.metrics[?(@.code == 'KM_SAVED')].value").value(hasItem(60.0)))
                .andExpect(jsonPath("$.metrics[?(@.code == 'KM_SAVED')].inputs.trips").value(hasItem(3)))
                .andExpect(jsonPath("$.metrics[?(@.code == 'CO2_AVOIDED')].value").value(hasItem(48.0)))
                .andExpect(jsonPath("$.metrics[?(@.code == 'OPTIMIZATION_SAVINGS')].available").value(hasItem(false)))
                .andExpect(jsonPath("$.metrics[?(@.code == 'OPTIMIZATION_SAVINGS')].unavailableReason")
                        .value(hasItem("NO_COST_PER_KM")))
                .andExpect(jsonPath("$.metrics[?(@.code == 'DOCUMENTS_READ')].value").value(hasItem(2)))
                .andExpect(jsonPath("$.metrics[?(@.code == 'ORDER_INTAKES')].value").value(hasItem(1)))
                .andExpect(jsonPath("$.metrics[?(@.code == 'INVOICE_RECOVERED')].money").value(hasItem(0.0)))
                .andExpect(jsonPath("$.omitted[0].code").value("LATE_DELIVERIES_AVOIDED"));
    }

    @Test
    @Order(2)
    @DisplayName("a viewer reads the value but may not change the assumptions")
    void viewerReadsOnly() throws Exception {
        mockMvc.perform(as(get(BASE + "/value"), VIEWER_AUTH, COMPANY_A)).andExpect(status().isOk());
        mockMvc.perform(as(put(BASE + "/hub/settings"), VIEWER_AUTH, COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"proactiveAlerts\":false}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(post(BASE + "/hub/proactive/scan"), VIEWER_AUTH, COMPANY_A))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(get(BASE + "/value"), VIEWER_AUTH, COMPANY_B)).andExpect(status().isForbidden());
    }

    @Test
    @Order(3)
    @DisplayName("an administrator sets a cost per km and a labour cost; the money follows, labelled as assumptions; audited")
    void assumptionsPriceTheSavings() throws Exception {
        mockMvc.perform(as(put(BASE + "/hub/settings"), ADMIN_AUTH, COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"proactiveAlerts\":true,\"assumptions\":{\"costPerKm\":2.5,\"currency\":\"PEN\","
                                + "\"hourlyLaborCost\":30,\"minutesPerDocumentRead\":6}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assumptions.costPerKm").value(2.5))
                .andExpect(jsonPath("$.assumptions.minutesPerDocumentRead").value(6))
                .andExpect(jsonPath("$.assumptions.planningMinutesPerOptimizedTrip").value(10));
        mockMvc.perform(as(get(BASE + "/value").param("from", FROM.toString()).param("to", TODAY.toString()),
                        ADMIN_AUTH, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.costPerKm.source").value("SETTING"))
                .andExpect(jsonPath("$.metrics[?(@.code == 'OPTIMIZATION_SAVINGS')].money").value(hasItem(150.0)))
                .andExpect(jsonPath("$.metrics[?(@.code == 'OPTIMIZATION_SAVINGS')].assumption").value(hasItem(true)))
                // 3 trips x 10 min = 0.5 h x 30 = 15.00
                .andExpect(jsonPath("$.metrics[?(@.code == 'PLANNING_HOURS_SAVED')].money").value(hasItem(15.0)))
                // 2 documents x 6 min = 0.2 h x 30 = 6.00
                .andExpect(jsonPath("$.metrics[?(@.code == 'DOCUMENTS_READ')].money").value(hasItem(6.0)));
        assertThat(count("SELECT count(*) FROM tms.audit_event WHERE company_id = '" + COMPANY_A
                + "' AND metadata LIKE '%aiHubSettings%'")).isOne();
        mockMvc.perform(as(put(BASE + "/hub/settings"), ADMIN_AUTH, COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"assumptions\":{\"costPerKm\":-3}}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @Order(4)
    @DisplayName("tenant isolation: company B sees its own 50 km and its default assumptions, never A's")
    void tenantIsolation() throws Exception {
        mockMvc.perform(as(get(BASE + "/value").param("from", FROM.toString()).param("to", TODAY.toString()),
                        ADMIN_AUTH, COMPANY_B))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.metrics[?(@.code == 'KM_SAVED')].value").value(hasItem(50.0)))
                .andExpect(jsonPath("$.metrics[?(@.code == 'DOCUMENTS_READ')].value").value(hasItem(1)))
                .andExpect(jsonPath("$.costPerKm.source").value(not("SETTING")))
                .andExpect(jsonPath("$.assumptions.costPerKm").doesNotExist());
        mockMvc.perform(as(get(BASE + "/hub/settings"), ADMIN_AUTH, COMPANY_B))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assumptions.hourlyLaborCost").doesNotExist());
        assertThat(countAsTenant(COMPANY_B,
                "SELECT count(*) FROM tms.company_settings WHERE ai_value_assumptions IS NOT NULL")).isZero();
        assertThat(countAsTenant(COMPANY_A,
                "SELECT count(*) FROM tms.company_settings WHERE ai_value_assumptions IS NOT NULL")).isOne();
    }

    @Test
    @Order(5)
    @DisplayName("the hub lists every capability with this month's metered calls and the token cost estimate")
    void hub() throws Exception {
        mockMvc.perform(as(put(BASE + "/hub/settings"), ADMIN_AUTH, COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assumptions\":{\"costPerKm\":2.5,\"aiCostPerMillionTokens\":10}}"))
                .andExpect(status().isOk());
        mockMvc.perform(as(get(BASE + "/hub"), ADMIN_AUTH, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availability").value("INSTALLATION_DISABLED"))
                .andExpect(jsonPath("$.capabilities.length()").value(11))
                .andExpect(jsonPath("$.capabilities[?(@.code == 'DOCUMENT_READER')].callsThisMonth").value(hasItem(2)))
                .andExpect(jsonPath("$.capabilities[?(@.code == 'DOCUMENT_READER')].on").value(hasItem(false)))
                .andExpect(jsonPath("$.capabilities[?(@.code == 'ORDER_INTAKE')].callsThisMonth").value(hasItem(2)))
                .andExpect(jsonPath("$.capabilities[?(@.code == 'ORDER_INTAKE')].okCallsThisMonth").value(hasItem(1)))
                .andExpect(jsonPath("$.capabilities[?(@.code == 'DELAY_RISK')].on").value(hasItem(true)))
                .andExpect(jsonPath("$.capabilities[?(@.code == 'DELAY_RISK')].reason").value(hasItem("RULE")))
                .andExpect(jsonPath("$.capabilities[?(@.code == 'ROUTE_OPTIMIZATION')].reason")
                        .value(hasItem("ALWAYS_ON")))
                .andExpect(jsonPath("$.usage.tokensThisMonth").value(3900))
                .andExpect(jsonPath("$.usage.estimatedCostThisMonth").value(0.039))
                .andExpect(jsonPath("$.proactive.enabled").value(true))
                .andExpect(jsonPath("$.proactive.scheduled").value(false));
        mockMvc.perform(as(get(BASE + "/hub/insights"), ADMIN_AUTH, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unavailable.length()").value(0));
    }

    @Test
    @Order(6)
    @DisplayName("proactive sweep: one bell entry per trip and type however often it runs; none for a customer")
    void proactiveDedup() throws Exception {
        Assumptions.assumeTrue(lateTripSeeded, "before 03:00 in Lima no stop can be an hour past a window today");
        for (int run = 0; run < 3; run++) {
            mockMvc.perform(as(post(BASE + "/hub/proactive/scan"), ADMIN_AUTH, COMPANY_A))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.enabled").value(true))
                    .andExpect(jsonPath("$.delayRisks").value(1))
                    .andExpect(jsonPath("$.criticalFindings").value(1));
        }
        assertThat(count("SELECT count(*) FROM tms.notification WHERE company_id = '" + COMPANY_A
                + "' AND type = 'AI_DELAY_RISK_HIGH' AND entity_id = '" + lateTrip + "' AND dedupe_key = "
                + "'AI_DELAY_RISK_HIGH:" + lateTrip + ":" + TODAY + "'")).isOne();
        assertThat(count("SELECT count(*) FROM tms.notification WHERE company_id = '" + COMPANY_A
                + "' AND type = 'AI_CRITICAL_FINDING' AND entity_id = '" + lateTrip + "'")).isOne();
        assertThat(count("SELECT count(*) FROM tms.customer_notification")).isZero();
        mockMvc.perform(as(get("/api/v1/notifications"), ADMIN_AUTH, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notifications[*].type").value(hasItem("AI_DELAY_RISK_HIGH")))
                .andExpect(jsonPath("$.notifications[*].type").value(hasItem("AI_CRITICAL_FINDING")));
        // Company B's bell is untouched.
        assertThat(countAsTenant(COMPANY_B, "SELECT count(*) FROM tms.notification")).isZero();
    }

    @Test
    @Order(7)
    @DisplayName("a company that switches proactive alerts off is not swept")
    void switchedOff() throws Exception {
        mockMvc.perform(as(put(BASE + "/hub/settings"), ADMIN_AUTH, COMPANY_B)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"proactiveAlerts\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proactiveAlerts").value(false));
        mockMvc.perform(as(post(BASE + "/hub/proactive/scan"), ADMIN_AUTH, COMPANY_B))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.raised").value(0));
    }

    // ------------------------------------------------------------------ fixture

    private static void optimised(String tripId, String source, String baselineKm, String resultKm) {
        execute("UPDATE tms.trip SET sequence_source = '" + source + "', sequence_changed_at = now(),"
                + " sequence_baseline_km = " + baselineKm + ", sequence_result_km = " + resultKm + " WHERE id = '"
                + tripId + "'");
    }

    private static String carrier(UUID companyId, String code, String name) {
        return scalar("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type, tax_id_value)"
                + " VALUES ('" + companyId + "', '" + code + "', '" + name + "', 'RUC', '20"
                + String.format("%09d", Math.abs(code.hashCode()) % 1_000_000_000) + "') RETURNING id");
    }

    private static String vehicle(UUID companyId, String carrierId, String emissionFactor) {
        int n = SEQUENCE.incrementAndGet();
        String type = scalar("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg, max_volume_m3,"
                + " max_pallets, emission_factor_kg_co2e_per_km) VALUES ('" + companyId + "', 'HVT-" + n
                + "', 'Rigid', 10000, 40, 20, " + (emissionFactor == null ? "NULL" : emissionFactor) + ") RETURNING id");
        return scalar("INSERT INTO tms.vehicle (company_id, vehicle_type_id, code, license_plate, carrier_id)"
                + " VALUES ('" + companyId + "', '" + type + "', 'HV-" + n + "', 'HUB-" + n + "', '" + carrierId
                + "') RETURNING id");
    }

    private static String location(UUID companyId, String code) {
        return scalar("INSERT INTO tms.location (company_id, code, name) VALUES ('" + companyId + "', '" + code
                + "', 'Place " + code + "') RETURNING id");
    }

    /** A trip of {@code day}: IN_TRANSIT (left at 00:05 Lima) or CONFIRMED. */
    private static String trip(UUID companyId, String carrierId, String vehicleId, LocalDate day, String status) {
        int n = SEQUENCE.incrementAndGet();
        String origin = location(companyId, "HORI-" + n);
        String run = scalar("INSERT INTO tms.planning_run (company_id, plan_number, origin_id, planning_date, status)"
                + " VALUES ('" + companyId + "', 'PL-HUB-" + n + "', '" + origin + "', '" + day + "', 'DRAFT')"
                + " RETURNING id");
        String planned = day + "T00:05:00-05:00";
        String confirmed = day + "T00:01:00-05:00";
        if ("IN_TRANSIT".equals(status)) {
            return scalar("INSERT INTO tms.trip (company_id, planning_run_id, planning_date, trip_number, carrier_id,"
                    + " vehicle_id, status, planned_departure_at, confirmed_at, actual_departure_at,"
                    + " snapshot_max_weight_kg, snapshot_max_volume_m3, snapshot_max_pallets, capacity_snapshot_at,"
                    + " confirmed_by, dispatched_by, ready_at, ready_by, dispatch_source) VALUES ('" + companyId
                    + "', '" + run + "', '" + day + "', 1, '" + carrierId + "', '" + vehicleId + "', 'IN_TRANSIT', '"
                    + planned + "', '" + confirmed + "', '" + planned + "', 10000, 40, 20, '" + confirmed + "', '"
                    + adminUserId + "', '" + adminUserId + "', '" + confirmed + "', '" + adminUserId
                    + "', 'OPERATOR') RETURNING id");
        }
        return scalar("INSERT INTO tms.trip (company_id, planning_run_id, planning_date, trip_number, carrier_id,"
                + " vehicle_id, status, planned_departure_at, confirmed_at, snapshot_max_weight_kg,"
                + " snapshot_max_volume_m3, snapshot_max_pallets, capacity_snapshot_at, confirmed_by) VALUES ('"
                + companyId + "', '" + run + "', '" + day + "', 1, '" + carrierId + "', '" + vehicleId
                + "', 'CONFIRMED', '" + planned + "', '" + confirmed + "', 10000, 40, 20, '" + confirmed + "', '"
                + adminUserId + "') RETURNING id");
    }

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

    private static String scalar(String sql) {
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
