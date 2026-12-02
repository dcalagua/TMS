package com.ebim.tms.planning.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.planning.application.review.ExecutionReviewJob;
import com.ebim.tms.planning.application.review.ExecutionReviewProperties;
import com.ebim.tms.planning.application.review.ExecutionReviewService;
import com.ebim.tms.planning.infrastructure.ExecutionReviewStore;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.CompanyScopeLoader;
import com.ebim.tms.shared.security.TestJwts;
import com.jayway.jsonpath.JsonPath;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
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
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

/**
 * ADR-047 end to end: a trip that left 40 minutes late, stopped 25 minutes by the road, took 45 minutes at a
 * customer planned for 10 and pressed «Llegué» a kilometre from the stored location is reviewed - by the
 * background job, on request and provisionally while it is on the road - and the reports (findings, CSV,
 * per carrier, per place) and the live map's «Detenido» say so. The carrier reads none of it.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(ExecutionReviewIntegrationTest.JwtDecoderOverride.class)
class ExecutionReviewIntegrationTest {

    private static final String PLANNING = "/api/v1/planning";
    private static final String TRIPS = PLANNING + "/trips";
    private static final String PORTAL = "/api/v1/portal/trips";
    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    private static final UUID ORGANIZATION = UUID.fromString("99999999-0000-4000-8000-000000000001");
    private static final UUID COMPANY = UUID.fromString("99999999-0000-4000-8000-0000000000c1");
    private static final UUID ADMIN_AUTH = UUID.fromString("99999999-0000-4000-8000-0000000000e1");
    private static final UUID OPERATOR_AUTH = UUID.fromString("99999999-0000-4000-8000-0000000000e2");

    private static final double[] ORIGIN = {-12.100000, -77.000000};
    private static final double[] CUSTOMER = {-12.050000, -77.040000};
    private static final double[] ROADSIDE = {-12.080000, -77.020000};
    /** About 1.1 km south of the customer: where «Llegué» is pressed. */
    private static final double[] REAL_DOOR = {-12.060000, -77.040000};

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private static String jdbcUrl;
    private static String origin;
    private static String destination;
    private static String carrier;
    private static String driverId;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ExecutionReviewStore store;

    @Autowired
    private ExecutionReviewService service;

    @Autowired
    private CompanyScopeLoader companyScopeLoader;

    @Autowired
    private ExecutionReviewProperties properties;

    @TestConfiguration(proxyBeanMethods = false)
    static class JwtDecoderOverride {
        @Bean
        @Primary
        JwtDecoder testJwtDecoder() {
            return TestJwts.decoder();
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_execution_review");
        seed();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    private static void seed() {
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%1$s', 'REV-ORG', 'Review Org');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%2$s', '%1$s', 'REV-A', 'Review Company', 'America/Lima');
                INSERT INTO tms.company_settings (company_id, dispatch_confirmation_mode) VALUES ('%2$s', 'MANUAL');
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES
                    ('%3$s', 'rev.admin@example.invalid', 'Office Admin');
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%1$s', '%2$s' FROM tms.app_user WHERE email = 'rev.admin@example.invalid';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = 'rev.admin@example.invalid'
                JOIN tms.role r ON r.code = 'COMPANY_ADMIN';
                """.formatted(ORGANIZATION, COMPANY, ADMIN_AUTH));
        origin = insertReturningId("INSERT INTO tms.location (company_id, code, name, latitude, longitude) VALUES ('"
                + COMPANY + "', 'CD-LIMA', 'CD Lima', " + ORIGIN[0] + ", " + ORIGIN[1] + ")");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + origin + "', 'ORIGIN')");
        destination = insertReturningId("INSERT INTO tms.location (company_id, code, name, latitude, longitude,"
                + " service_time_minutes) VALUES ('" + COMPANY + "', 'CLIENTE-1', 'Cliente Uno', " + CUSTOMER[0] + ", "
                + CUSTOMER[1] + ", 10)");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + destination + "', 'DESTINATION')");
        carrier = insertReturningId("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type,"
                + " tax_id_value) VALUES ('" + COMPANY + "', 'TRSA', 'Transportes SA', 'RUC', '20100000019')");
        driverId = insertReturningId("INSERT INTO tms.driver (company_id, code, first_name, last_name, document_type,"
                + " document_number, license_number, carrier_id) VALUES ('" + COMPANY + "', 'CH-01', 'Pedro',"
                + " 'Ramírez', 'DNI', '40404040', 'Q40404040', '" + carrier + "')");
        execute("""
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES ('%1$s', 'rev.op@example.invalid', 'Op');
                INSERT INTO tms.membership (app_user_id, organization_id, company_id, carrier_id)
                SELECT id, '%2$s', '%3$s', '%4$s' FROM tms.app_user WHERE email = 'rev.op@example.invalid';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = 'rev.op@example.invalid'
                JOIN tms.role r ON r.code = 'CARRIER_OPERATOR';
                """.formatted(OPERATOR_AUTH, ORGANIZATION, COMPANY, carrier));
    }

    // -----------------------------------------------------------------------------------------

    @Test
    @DisplayName("a completed trip is reviewed by the job and on request; the reports and the CSV show its findings")
    void completedTripIsReviewedAndReported() throws Exception {
        String first = ranTrip();
        String second = ranTrip();

        // Before any review is stored, the answer is computed now and says so.
        asUser(ADMIN_AUTH, get(TRIPS + "/" + first + "/execution-review")).andExpect(status().isOk())
                .andExpect(jsonPath("$.provisional").value(true))
                .andExpect(jsonPath("$.tripStatus").value("COMPLETED"));

        // The background review stores both.
        new ExecutionReviewJob(store, service, companyScopeLoader, properties, Clock.systemUTC()).reviewCompletedTrips();
        assertThat(value("SELECT count(*) FROM tms.trip_execution_review WHERE trip_id IN ('" + first + "', '" + second
                + "')")).isEqualTo("2");

        String review = asUser(ADMIN_AUTH, get(TRIPS + "/" + first + "/execution-review")).andExpect(status().isOk())
                .andExpect(jsonPath("$.provisional").value(false))
                .andExpect(jsonPath("$.gps.quality").value("COMPLETE"))
                .andReturn().getResponse().getContentAsString();
        List<String> types = JsonPath.read(review, "$.findings[*].type");
        assertThat(types).contains("DEPOT_DELAY", "LONG_STOP", "CUSTOMER_WAIT", "LOCATION_MISMATCH")
                .doesNotContain("ARRIVAL_NOT_MARKED");
        assertThat((List<Integer>) JsonPath.read(review, "$.findings[?(@.type == 'LOCATION_MISMATCH')].distanceM"))
                .allSatisfy(distance -> assertThat(distance).isBetween(1000, 1200));
        assertThat((List<String>) JsonPath.read(review, "$.findings[?(@.type == 'CUSTOMER_WAIT')].locationName"))
                .containsExactly("Cliente Uno");

        // «Recalcular» replaces it as a whole.
        asUser(ADMIN_AUTH, post(TRIPS + "/" + first + "/execution-review/recompute")).andExpect(status().isOk())
                .andExpect(jsonPath("$.provisional").value(false));
        assertThat(value("SELECT count(*) FROM tms.trip_execution_finding WHERE trip_id = '" + first
                + "' AND finding_type = 'LONG_STOP'")).isEqualTo("1");

        String today = LocalDate.now(LIMA).toString();
        String yesterday = LocalDate.now(LIMA).minusDays(1).toString();
        String range = "?dateFrom=" + yesterday + "&dateTo=" + today;
        // Other tests of this class review trips of the same day too, so counts are "at least".
        String longStops = asUser(ADMIN_AUTH, get(PLANNING + "/execution-review/findings" + range + "&type=LONG_STOP"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].carrierName").value("Transportes SA"))
                .andExpect(jsonPath("$.content[0].shipmentNumber").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        assertThat(((Number) JsonPath.read(longStops, "$.totalElements")).intValue()).isGreaterThanOrEqualTo(2);
        assertThat((List<String>) JsonPath.read(longStops, "$.content[*].tripId")).contains(first, second);
        String csv = asUser(ADMIN_AUTH, get(PLANNING + "/execution-review/findings/export" + range))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(csv).contains("Detención prolongada").contains("Transportes SA");

        String summary = asUser(ADMIN_AUTH, get(PLANNING + "/execution-review/summary" + range + "&groupBy=CARRIER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].name").value("Transportes SA"))
                .andExpect(jsonPath("$.totals.minutesLost").isNumber())
                .andReturn().getResponse().getContentAsString();
        assertThat(((Number) JsonPath.read(summary, "$.rows[0].reviewedTrips")).intValue()).isGreaterThanOrEqualTo(2);
        assertThat(((Number) JsonPath.read(summary, "$.rows[0].countsByType.LONG_STOP")).intValue())
                .isGreaterThanOrEqualTo(2);
        // 40 late + 25 stopped + 35 beyond the planned 10 at the customer, per trip.
        assertThat(((Number) JsonPath.read(summary, "$.rows[0].minutesLost")).doubleValue()).isGreaterThanOrEqualTo(190);

        String places = asUser(ADMIN_AUTH, get(PLANNING + "/execution-review/locations" + range + "&onlyIssues=true"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(places, "$[*].name")).containsExactly("Cliente Uno");
        assertThat(((Number) JsonPath.read(places, "$[0].mismatchVisits")).intValue()).isGreaterThanOrEqualTo(2);
        assertThat(((Number) JsonPath.read(places, "$[0].suggestedLatitude")).doubleValue())
                .isCloseTo(REAL_DOOR[0], org.assertj.core.data.Offset.offset(0.0001));
        assertThat(((Number) JsonPath.read(places, "$[0].averageServiceMinutes")).doubleValue()).isEqualTo(45.0);

        // A range longer than 92 days is refused.
        asUser(ADMIN_AUTH, get(PLANNING + "/execution-review/findings?dateFrom=2026-01-01&dateTo=2026-12-31"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("on the road: a provisional review with an ongoing stop, and «Detenido» on the live map")
    void onTheRoad() throws Exception {
        String trip = dispatchedTrip();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MINUTES);
        execute("UPDATE tms.trip SET actual_departure_at = '" + now.minusMinutes(60) + "', ready_at = '"
                + now.minusMinutes(61) + "', confirmed_at = '" + now.minusMinutes(62) + "' WHERE id = '" + trip + "'");
        drive(trip, ORIGIN, ROADSIDE, now.minusMinutes(60), 20);
        still(trip, ROADSIDE, now.minusMinutes(39), 38);

        asUser(ADMIN_AUTH, get(TRIPS + "/" + trip + "/execution-review")).andExpect(status().isOk())
                .andExpect(jsonPath("$.provisional").value(true))
                .andExpect(jsonPath("$.findings[?(@.type == 'LONG_STOP')].detail.ongoing").value(true));

        String fleet = asUser(ADMIN_AUTH, get("/api/v1/monitoring/live-fleet")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<Integer> stopped = JsonPath.read(fleet, "$.vehicles[?(@.tripId == '" + trip + "')].stoppedMinutes");
        assertThat(stopped).singleElement().satisfies(minutes -> assertThat(minutes).isGreaterThanOrEqualTo(30));
    }

    @Test
    @DisplayName("the carrier reads none of it: 403 through the API, zero rows under its RLS")
    void carrierSeesNothing() throws Exception {
        String trip = ranTrip();
        asUser(ADMIN_AUTH, post(TRIPS + "/" + trip + "/execution-review/recompute")).andExpect(status().isOk());

        asUser(OPERATOR_AUTH, get(TRIPS + "/" + trip + "/execution-review")).andExpect(status().isForbidden());
        asUser(OPERATOR_AUTH, get(PLANNING + "/execution-review/findings")).andExpect(status().isForbidden());
        assertThat(asRuntimeRole(carrier, "SELECT count(*) FROM tms.trip_execution_finding WHERE trip_id = '" + trip
                + "'")).isEqualTo("0");
        assertThat(asRuntimeRole(null, "SELECT count(*) FROM tms.trip_execution_finding WHERE trip_id = '" + trip
                + "'")).isNotEqualTo("0");
    }

    // -----------------------------------------------------------------------------------------

    /**
     * A trip that ran badly, completed, its times moved five hours back so the GPS track can be laid out:
     * left 40 minutes late, stopped 25 minutes by the road, 45 minutes at the customer (planned 10), «Llegué»
     * pressed 1.1 km from the stored location.
     */
    private String ranTrip() throws Exception {
        String trip = dispatchedTrip();
        String stopId = JsonPath.read(asUser(OPERATOR_AUTH, get(PORTAL + "/" + trip)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.stops[0].stopId");
        asUser(OPERATOR_AUTH, post(PORTAL + "/" + trip + "/stops/" + stopId + "/arrive")
                .header(ApiHeaders.IDEMPOTENCY_KEY, UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"latitude\": " + REAL_DOOR[0] + ", \"longitude\": " + REAL_DOOR[1] + "}"))
                .andExpect(status().isOk());
        asUser(OPERATOR_AUTH, post(PORTAL + "/" + trip + "/stops/" + stopId + "/complete")
                .header(ApiHeaders.IDEMPOTENCY_KEY, UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        asUser(ADMIN_AUTH, post(TRIPS + "/" + trip + "/complete").contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":" + version(trip) + "}")).andExpect(status().isOk());

        OffsetDateTime t0 = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MINUTES).minusHours(5);
        execute("UPDATE tms.trip SET confirmed_at = '" + t0.minusHours(2) + "', ready_at = '" + t0.minusMinutes(5)
                + "', planned_departure_at = '" + t0.minusMinutes(40) + "', actual_departure_at = '" + t0
                + "', actual_completion_at = '" + t0.plusHours(3) + "' WHERE id = '" + trip + "'");
        execute("UPDATE tms.trip_stop SET actual_arrival_at = '" + t0.plusMinutes(60) + "', service_started_at ="
                + " CASE WHEN service_started_at IS NULL THEN NULL ELSE '" + t0.plusMinutes(60) + "'::timestamptz END,"
                + " actual_departure_at = '" + t0.plusMinutes(105) + "' WHERE trip_id = '" + trip + "'");
        drive(trip, ORIGIN, ROADSIDE, t0, 15);
        still(trip, ROADSIDE, t0.plusMinutes(16), 25);
        drive(trip, ROADSIDE, CUSTOMER, t0.plusMinutes(42), 15);
        still(trip, CUSTOMER, t0.plusMinutes(58), 120);
        return trip;
    }

    private String dispatchedTrip() throws Exception {
        LocalDate date = LocalDate.now(LIMA).plusDays(SEQUENCE.incrementAndGet() % 60 + 1);
        String order = order(date);
        String run = JsonPath.read(asUser(ADMIN_AUTH, post(PLANNING + "/runs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"originId\":\"" + origin + "\",\"planningDate\":\"" + date + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.run.id");
        String departure = date.atTime(8, 0).atZone(LIMA).toOffsetDateTime().toString();
        String trip = JsonPath.read(asUser(ADMIN_AUTH, post(PLANNING + "/runs/" + run + "/trips")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleId\":\"" + vehicle() + "\",\"plannedDepartureAt\":\"" + departure
                                + "\",\"version\":0}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.trip.id");
        asUser(ADMIN_AUTH, post(TRIPS + "/" + trip + "/assignments").contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"" + order + "\"}")).andExpect(status().isOk());
        execute("UPDATE tms.trip SET driver_id = NULL WHERE id = '" + trip + "'");
        asUser(ADMIN_AUTH, put(TRIPS + "/" + trip + "/driver").contentType(MediaType.APPLICATION_JSON)
                .content("{\"driverId\":\"" + driverId + "\",\"version\":" + version(trip) + "}"))
                .andExpect(status().isOk());
        asUser(ADMIN_AUTH, post(PLANNING + "/runs/" + run + "/confirm").contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}")).andExpect(status().isOk());
        asUser(ADMIN_AUTH, post(TRIPS + "/" + trip + "/ready").contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":" + version(trip) + "}")).andExpect(status().isOk());
        asUser(ADMIN_AUTH, post(TRIPS + "/" + trip + "/dispatch").contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":" + version(trip) + "}")).andExpect(status().isOk());
        return trip;
    }

    private static void drive(String trip, double[] from, double[] to, OffsetDateTime start, int minutes) {
        StringBuilder sql = new StringBuilder("INSERT INTO tms.tracking_position (company_id, trip_id, occurred_at,"
                + " latitude, longitude, provider) VALUES ");
        for (int minute = 0; minute <= minutes; minute++) {
            double f = (double) minute / minutes;
            sql.append(minute == 0 ? "" : ", ").append(row(trip, start.plusMinutes(minute),
                    from[0] + f * (to[0] - from[0]), from[1] + f * (to[1] - from[1])));
        }
        execute(sql + " ON CONFLICT DO NOTHING");
    }

    private static void still(String trip, double[] where, OffsetDateTime start, int minutes) {
        StringBuilder sql = new StringBuilder("INSERT INTO tms.tracking_position (company_id, trip_id, occurred_at,"
                + " latitude, longitude, provider) VALUES ");
        for (int minute = 0; minute <= minutes; minute++) {
            sql.append(minute == 0 ? "" : ", ").append(row(trip, start.plusMinutes(minute),
                    where[0] + (minute % 2) * 0.00005, where[1]));
        }
        execute(sql + " ON CONFLICT DO NOTHING");
    }

    private static String row(String trip, OffsetDateTime at, double latitude, double longitude) {
        return String.format(Locale.ROOT, "('%s', '%s', '%s', %.6f, %.6f, 'carrier-app')", COMPANY, trip, at,
                latitude, longitude);
    }

    private static String version(String tripId) {
        return value("SELECT version FROM tms.trip WHERE id = '" + tripId + "'");
    }

    private ResultActions asUser(UUID auth, AbstractMockHttpServletRequestBuilder<?> builder) throws Exception {
        builder.header("Authorization", "Bearer " + TestJwts.validFor(auth));
        builder.header(ApiHeaders.COMPANY_ID, COMPANY.toString());
        return mockMvc.perform(builder);
    }

    private static String order(LocalDate serviceDate) {
        int number = SEQUENCE.incrementAndGet();
        String id = insertReturningId("INSERT INTO tms.transport_order (company_id, order_number, origin_id,"
                + " destination_id, service_date, status, total_weight_kg, total_volume_m3, total_pallets,"
                + " customer_name, external_source, external_reference) VALUES ('" + COMPANY + "', 'TO-REV-"
                + String.format(Locale.ROOT, "%06d", number) + "', '" + origin + "', '" + destination + "', '"
                + serviceDate + "', 'READY_FOR_PLANNING', 1000, 10, 10, 'Cliente Uno SAC', 'SAPB1_PE', 'PED-REV-"
                + number + "')");
        execute("INSERT INTO tms.transport_order_line (order_id, line_number, material_code, material_description,"
                + " quantity, uom) VALUES ('" + id + "', 1, 'SKU-100', 'Cemento', 100, 'UN')");
        return id;
    }

    private static String vehicle() {
        int number = SEQUENCE.incrementAndGet();
        String type = insertReturningId("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg,"
                + " max_volume_m3, max_pallets) VALUES ('" + COMPANY + "', 'REV-TYPE-" + number
                + "', 'Type', 100000, 400, 1000)");
        return insertReturningId("INSERT INTO tms.vehicle (company_id, code, license_plate, carrier_id,"
                + " vehicle_type_id) VALUES ('" + COMPANY + "', 'REV-VEH-" + number + "', '"
                + String.format(Locale.ROOT, "R%02d-%03d", number % 100, number) + "', '" + carrier + "', '" + type
                + "')");
    }

    private static String asRuntimeRole(String carrierId, String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl)) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                statement.execute("SELECT set_config('tms.company_id', '" + COMPANY + "', true), set_config("
                        + "'tms.carrier_id', '" + (carrierId == null ? "" : carrierId) + "', true)");
                statement.execute("SET LOCAL ROLE tms_app");
                try (var resultSet = statement.executeQuery(sql)) {
                    resultSet.next();
                    return resultSet.getString(1);
                }
            } finally {
                connection.rollback();
            }
        } catch (SQLException failed) {
            throw new IllegalStateException("could not run " + sql, failed);
        }
    }

    private static String insertReturningId(String sql) {
        return value(sql + " RETURNING id");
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
