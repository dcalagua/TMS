package com.ebim.tms.intelligence.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.TestJwts;
import com.jayway.jsonpath.JsonPath;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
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
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * ADR-036 end to end on PostgreSQL: the rule before any fit, a fit by an administrator (and not by a
 * viewer), predictions learned from the company's history with their reasons, the copilot's
 * DELAY_RISK finding built from them, the held-out backtest, and tenant isolation of both the
 * predictions and the stored model (V84, RLS).
 *
 * <p>History: for 40 days, carrier SLOW served the north destination an hour after its window
 * closed and carrier FAST a quarter of an hour after its ETA - well inside. Tomorrow each has a trip
 * there with the same plan.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DelayRiskApiIntegrationTest.Overrides.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DelayRiskApiIntegrationTest {

    private static final String BASE = "/api/v1/intelligence/delay-risk";
    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final LocalDate TODAY = LocalDate.now(LIMA);
    private static final LocalDate TOMORROW = TODAY.plusDays(1);
    private static final int HISTORY_DAYS = 40;

    private static final UUID ORGANIZATION = UUID.fromString("d1d1d1d1-0000-4000-8000-000000000001");
    private static final UUID COMPANY_A = UUID.fromString("d1d1d1d1-0000-4000-8000-0000000000c1");
    private static final UUID COMPANY_B = UUID.fromString("d1d1d1d1-0000-4000-8000-0000000000c2");
    private static final UUID ADMIN_AUTH = UUID.fromString("d1d1d1d1-0000-4000-8000-0000000000e1");
    private static final UUID VIEWER_AUTH = UUID.fromString("d1d1d1d1-0000-4000-8000-0000000000e2");

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private static String jdbcUrl;
    private static String adminUserId;
    private static String slowTrip;
    private static String fastTrip;
    private static String tripOfB;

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
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_delay_risk_api");
        seed();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    private static void seed() {
        execute("INSERT INTO tms.organization (id, code, name) VALUES ('" + ORGANIZATION + "', 'DR-ORG', 'DR Org')");
        execute("INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES ('" + COMPANY_A + "', '"
                + ORGANIZATION + "', 'DR-A', 'Company A', 'America/Lima'), ('" + COMPANY_B + "', '" + ORGANIZATION
                + "', 'DR-B', 'Company B', 'America/Lima')");
        execute("INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES ('" + ADMIN_AUTH
                + "', 'dr.admin@example.invalid', 'DR Admin'), ('" + VIEWER_AUTH
                + "', 'dr.viewer@example.invalid', 'DR Viewer')");
        adminUserId = scalar("SELECT id FROM tms.app_user WHERE email = 'dr.admin@example.invalid'");
        membership("dr.admin@example.invalid", COMPANY_A, "COMPANY_ADMIN");
        membership("dr.admin@example.invalid", COMPANY_B, "COMPANY_ADMIN");
        membership("dr.viewer@example.invalid", COMPANY_A, "VIEWER");

        String slow = carrier(COMPANY_A, "SLOW", "Transportes Lentos");
        String fast = carrier(COMPANY_A, "FAST", "Transportes Rapidos");
        String slowVehicle = vehicle(COMPANY_A, slow);
        String fastVehicle = vehicle(COMPANY_A, fast);
        String north = location(COMPANY_A, "NORTE");

        for (int d = 2; d < 2 + HISTORY_DAYS; d++) {
            LocalDate day = TODAY.minusDays(d);
            String slowDone = trip(COMPANY_A, slow, slowVehicle, day, "IN_TRANSIT");
            stop(COMPANY_A, slowDone, north, day, "COMPLETED", day + "T21:00:00-05:00");
            String fastDone = trip(COMPANY_A, fast, fastVehicle, day, "IN_TRANSIT");
            stop(COMPANY_A, fastDone, north, day, "COMPLETED", day + "T10:15:00-05:00");
        }
        slowTrip = trip(COMPANY_A, slow, slowVehicle, TOMORROW, "CONFIRMED");
        stop(COMPANY_A, slowTrip, north, TOMORROW, "PENDING", null);
        fastTrip = trip(COMPANY_A, fast, fastVehicle, TOMORROW, "CONFIRMED");
        stop(COMPANY_A, fastTrip, north, TOMORROW, "PENDING", null);

        String carrierB = carrier(COMPANY_B, "BCAR", "Carrier B");
        tripOfB = trip(COMPANY_B, carrierB, vehicle(COMPANY_B, carrierB), TOMORROW, "CONFIRMED");
        stop(COMPANY_B, tripOfB, location(COMPANY_B, "BDEST"), TOMORROW, "PENDING", null);
    }

    @Test
    @Order(1)
    @DisplayName("before any fit the rule answers, and says so")
    void ruleBeforeFit() throws Exception {
        mockMvc.perform(as(get(BASE + "/trips").param("date", TOMORROW.toString()), ADMIN_AUTH, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.model.provenance").value("RULE"))
                .andExpect(jsonPath("$.model.sampleSize").value(0))
                .andExpect(jsonPath("$.trips.length()").value(2))
                .andExpect(jsonPath("$.trips[0].stops[0].provenance").value("RULE"))
                .andExpect(jsonPath("$.trips[0].band").value("LOW"));
    }

    @Test
    @Order(2)
    @DisplayName("a VIEWER reads predictions but may not refit; nobody without a membership reads another company")
    void viewerCannotFit() throws Exception {
        mockMvc.perform(as(get(BASE + "/trips").param("date", TOMORROW.toString()), VIEWER_AUTH, COMPANY_A))
                .andExpect(status().isOk());
        mockMvc.perform(as(post(BASE + "/fit"), VIEWER_AUTH, COMPANY_A)).andExpect(status().isForbidden());
        mockMvc.perform(as(get(BASE + "/trips"), VIEWER_AUTH, COMPANY_B)).andExpect(status().isForbidden());
        assertThat(count("SELECT count(*) FROM tms.delay_risk_model")).isZero();
    }

    @Test
    @Order(3)
    @DisplayName("an administrator fits company A from its 80 served stops")
    void adminFits() throws Exception {
        mockMvc.perform(as(post(BASE + "/fit"), ADMIN_AUTH, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sampleSize").value(2 * HISTORY_DAYS))
                .andExpect(jsonPath("$.lateCount").value(HISTORY_DAYS))
                .andExpect(jsonPath("$.provenance").value("HISTORY"))
                .andExpect(jsonPath("$.destinationsMeasured").value(1));
        assertThat(count("SELECT count(*) FROM tms.delay_risk_model WHERE company_id = '" + COMPANY_A
                + "' AND sample_size = 80 AND fitted_by = '" + adminUserId + "'")).isOne();
        assertThat(count("SELECT count(*) FROM tms.audit_event WHERE company_id = '" + COMPANY_A
                + "' AND metadata LIKE '%delayRiskModelFitted%'")).isOne();
    }

    @Test
    @Order(4)
    @DisplayName("the late carrier's trip is HIGH risk from history, with the carrier as a reason; the other is LOW")
    void predictionsFromHistory() throws Exception {
        String body = mockMvc.perform(as(get(BASE + "/trips").param("date", TOMORROW.toString()), ADMIN_AUTH,
                        COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.model.provenance").value("HISTORY"))
                .andExpect(jsonPath("$.model.sampleSize").value(80))
                .andExpect(jsonPath("$.trips.length()").value(2))
                .andExpect(jsonPath("$.trips[0].tripId").value(slowTrip))
                .andExpect(jsonPath("$.trips[0].band").value("HIGH"))
                .andExpect(jsonPath("$.trips[0].provenance").value("HISTORY"))
                .andExpect(jsonPath("$.trips[0].carrierName").value("Transportes Lentos"))
                .andExpect(jsonPath("$.trips[0].factors[*].code", hasItem("CARRIER")))
                .andExpect(jsonPath("$.trips[0].stops[0].sampleSize").value(80))
                .andExpect(jsonPath("$.trips[0].stops[0].expectedDelayMinutes", greaterThan(0)))
                .andExpect(jsonPath("$.trips[1].tripId").value(fastTrip))
                .andExpect(jsonPath("$.trips[1].band").value("LOW"))
                .andReturn().getResponse().getContentAsString();
        List<Object> factors = JsonPath.read(body, "$.trips[0].factors[?(@.code == 'CARRIER')].lateRate");
        assertThat(((Number) factors.get(0)).doubleValue()).isEqualTo(1.0);

        // Workstream E2: the narrowed reads carry the same trip-level answer. stops=false keeps every
        // trip and its band and empties the stop lists (the live map); tripId keeps one trip, stops
        // included (the trip workspace).
        mockMvc.perform(as(get(BASE + "/trips").param("date", TOMORROW.toString()).param("stops", "false"),
                        ADMIN_AUTH, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trips.length()").value(2))
                .andExpect(jsonPath("$.trips[0].tripId").value(slowTrip))
                .andExpect(jsonPath("$.trips[0].band").value("HIGH"))
                .andExpect(jsonPath("$.trips[0].stops.length()").value(0))
                .andExpect(jsonPath("$.trips[1].stops.length()").value(0));
        mockMvc.perform(as(get(BASE + "/trips").param("date", TOMORROW.toString()).param("tripId", fastTrip),
                        ADMIN_AUTH, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trips.length()").value(1))
                .andExpect(jsonPath("$.trips[0].tripId").value(fastTrip))
                .andExpect(jsonPath("$.trips[0].band").value("LOW"))
                .andExpect(jsonPath("$.trips[0].stops.length()", greaterThan(0)));
    }

    @Test
    @Order(5)
    @DisplayName("the copilot's DELAY_RISK finding is built from the predictions")
    void copilotUsesPredictions() throws Exception {
        mockMvc.perform(as(get("/api/v1/intelligence/control-tower/briefing").param("date", TOMORROW.toString()),
                        ADMIN_AUTH, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.findings[?(@.code == 'DELAY_RISK')].severity").value(hasItem("HIGH")))
                .andExpect(jsonPath("$.findings[?(@.code == 'DELAY_RISK')].items[0].kind")
                        .value(hasItem("PREDICTED_HISTORY")));
    }

    @Test
    @Order(6)
    @DisplayName("company B sees only its own trip, with the rule - not A's model - and RLS hides A's model row")
    void tenantIsolation() throws Exception {
        mockMvc.perform(as(get(BASE + "/trips").param("date", TOMORROW.toString()), ADMIN_AUTH, COMPANY_B))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.model.provenance").value("RULE"))
                .andExpect(jsonPath("$.model.sampleSize").value(0))
                .andExpect(jsonPath("$.trips.length()").value(1))
                .andExpect(jsonPath("$.trips[0].tripId").value(tripOfB));
        assertThat(countAsTenant(COMPANY_B, "SELECT count(*) FROM tms.delay_risk_model")).isZero();
        assertThat(countAsTenant(COMPANY_A, "SELECT count(*) FROM tms.delay_risk_model")).isOne();
        // B's fit reads B's history only: none.
        mockMvc.perform(as(post(BASE + "/fit"), ADMIN_AUTH, COMPANY_B))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sampleSize").value(0))
                .andExpect(jsonPath("$.provenance").value("RULE"));
    }

    @Test
    @Order(7)
    @DisplayName("the backtest fits on the days before the period and is calibrated on it")
    void backtest() throws Exception {
        LocalDate from = TODAY.minusDays(11);
        LocalDate to = TODAY.minusDays(2);
        mockMvc.perform(as(get(BASE + "/backtest").param("from", from.toString()).param("to", to.toString()),
                        VIEWER_AUTH, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trainTo").value(from.minusDays(1).toString()))
                .andExpect(jsonPath("$.trainSampleSize").value(2 * (HISTORY_DAYS - 10)))
                .andExpect(jsonPath("$.provenance").value("HISTORY"))
                .andExpect(jsonPath("$.calibration.stops").value(20))
                .andExpect(jsonPath("$.calibration.late").value(10))
                .andExpect(jsonPath("$.calibration.bands[2].label").value("HIGH"))
                .andExpect(jsonPath("$.calibration.bands[2].stops").value(10))
                .andExpect(jsonPath("$.calibration.bands[2].actualRate").value(1.0))
                .andExpect(jsonPath("$.calibration.bands[0].actualRate").value(0.0));
        mockMvc.perform(as(get(BASE + "/backtest").param("from", TODAY.minusDays(200).toString())
                        .param("to", to.toString()), VIEWER_AUTH, COMPANY_A))
                .andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ fixture

    private static String carrier(UUID companyId, String code, String name) {
        return scalar("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type, tax_id_value)"
                + " VALUES ('" + companyId + "', '" + code + "', '" + name + "', 'RUC', '20"
                + String.format("%09d", Math.abs(code.hashCode()) % 1_000_000_000) + "') RETURNING id");
    }

    private static String vehicle(UUID companyId, String carrierId) {
        int n = SEQUENCE.incrementAndGet();
        String type = scalar("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg, max_volume_m3,"
                + " max_pallets) VALUES ('" + companyId + "', 'DVT-" + n + "', 'Rigid', 10000, 40, 20) RETURNING id");
        return scalar("INSERT INTO tms.vehicle (company_id, vehicle_type_id, code, license_plate, carrier_id)"
                + " VALUES ('" + companyId + "', '" + type + "', 'DV-" + n + "', 'DRP-" + n + "', '" + carrierId
                + "') RETURNING id");
    }

    private static String location(UUID companyId, String code) {
        return scalar("INSERT INTO tms.location (company_id, code, name) VALUES ('" + companyId + "', '" + code
                + "', 'Place " + code + "') RETURNING id");
    }

    /** A trip of {@code day} planned to leave at 09:00 Lima: IN_TRANSIT (left on time) or CONFIRMED. */
    private static String trip(UUID companyId, String carrierId, String vehicleId, LocalDate day, String status) {
        int n = SEQUENCE.incrementAndGet();
        String origin = location(companyId, "ORI-" + n);
        String run = scalar("INSERT INTO tms.planning_run (company_id, plan_number, origin_id, planning_date, status)"
                + " VALUES ('" + companyId + "', 'PL-DR-" + n + "', '" + origin + "', '" + day + "', 'DRAFT')"
                + " RETURNING id");
        String planned = day + "T09:00:00-05:00";
        String confirmed = day + "T06:00:00-05:00";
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

    /** One stop, window 06:00-20:00, stamped ETA 10:00 (departure 10:20); served when {@code arrival} is set. */
    private static void stop(UUID companyId, String tripId, String destination, LocalDate day, String status,
            String arrival) {
        String eta = "'" + day + "T10:00:00-05:00'";
        String etaDeparture = "'" + day + "T10:20:00-05:00'";
        String departure = arrival == null ? "NULL" : "'" + arrival + "'::timestamptz + interval '20 minutes'";
        execute("INSERT INTO tms.trip_stop (company_id, trip_id, destination_id, sequence, service_window_start,"
                + " service_window_end, execution_status, actual_arrival_at, actual_departure_at, eta_arrival_at,"
                + " eta_departure_at, eta_source, eta_calculated_at) VALUES ('" + companyId + "', '" + tripId + "', '"
                + destination + "', 1, '06:00', '20:00', '" + status + "', "
                + (arrival == null ? "NULL" : "'" + arrival + "'") + ", " + departure + ", " + eta + ", "
                + etaDeparture + ", 'MEASURED_ROUTE', " + eta + ")");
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
