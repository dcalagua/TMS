package com.ebim.tms.planning.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.TestJwts;
import com.jayway.jsonpath.JsonPath;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Route sequence optimisation through the real HTTP chain and real PostgreSQL (ADR-034, V78): the
 * {@code tms_app} tenant-scoped connection (ADR-005), the routing port's geodesic estimator
 * (ADR-010, no vendor configured), and the audit trail.
 *
 * <p>The trip is the demo's: four customers on a line running south from the depot in Lima,
 * assigned in the order D4, D1, D3, D2 - so the run zig-zags up and down the line. The optimiser
 * must drive it outwards once.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(RouteOptimizationIntegrationTest.JwtDecoderOverride.class)
class RouteOptimizationIntegrationTest {

    private static final String PLANNING = "/api/v1/planning";

    private static final UUID ORGANIZATION = UUID.fromString("7b7b7b7b-0000-4000-8000-000000000001");
    private static final UUID COMPANY_A = UUID.fromString("7b7b7b7b-0000-4000-8000-0000000000a1");
    private static final UUID COMPANY_B = UUID.fromString("7b7b7b7b-0000-4000-8000-0000000000b1");
    private static final UUID PLANNER_AUTH = UUID.fromString("7b7b7b7b-0000-4000-8000-0000000000e1");

    private static final String[] DEPOT = {"-12.046374", "-77.042793"};
    /** South of the depot, roughly 4.5 km apart: D1 nearest, D4 farthest. */
    private static final String[][] LINE = {
        {"-12.0860", "-77.0350"}, {"-12.1260", "-77.0270"}, {"-12.1660", "-77.0190"}, {"-12.2060", "-77.0110"},
    };

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private static String jdbcUrl;

    @Autowired
    private MockMvc mockMvc;

    private String plannerToken;

    @TestConfiguration(proxyBeanMethods = false)
    static class JwtDecoderOverride {
        @Bean
        @Primary
        JwtDecoder testJwtDecoder() {
            return TestJwts.decoder();
        }
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_route_optimization");
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%s', 'RO-ORG', 'Route Optimisation Org');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%s', '%s', 'RO-A', 'Company A', 'America/Lima'),
                    ('%s', '%s', 'RO-B', 'Company B', 'America/Lima');
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES
                    ('%s', 'ro.planner@example.invalid', 'Route Planner');
                """.formatted(ORGANIZATION, COMPANY_A, ORGANIZATION, COMPANY_B, ORGANIZATION, PLANNER_AUTH));
        membership(COMPANY_A);
        membership(COMPANY_B);
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    private static void membership(UUID companyId) {
        execute("""
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%s', '%s' FROM tms.app_user WHERE email = 'ro.planner@example.invalid';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = 'ro.planner@example.invalid'
                JOIN tms.role r ON r.code = 'COMPANY_ADMIN'
                WHERE m.company_id = '%s';
                """.formatted(ORGANIZATION, companyId, companyId));
    }

    @BeforeEach
    void mintToken() {
        plannerToken = TestJwts.validFor(PLANNER_AUTH);
    }

    @Test
    @DisplayName("a zig-zag trip: propose, refuse a stale version, apply, audit, and nothing left to gain")
    void proposesAndAppliesAShorterOrder() throws Exception {
        ZigZag trip = zigZagTrip("ZZ");

        String proposal = propose(trip.id(), COMPANY_A)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.applicable").value(true))
                .andExpect(jsonPath("$.improved").value(true))
                .andExpect(jsonPath("$.algorithm").value("JSPRIT_VRPTW"))
                // No routing vendor in tests: every leg is the geodesic estimator's (ADR-010).
                .andExpect(jsonPath("$.provenance").value("ESTIMATE"))
                .andExpect(jsonPath("$.departureAssumed").value(true))
                .andReturn().getResponse().getContentAsString();

        List<String> proposed = JsonPath.read(proposal, "$.proposed.destinationIds");
        assertThat(proposed).containsExactlyElementsOf(trip.lineOrder());
        double currentKm = ((Number) JsonPath.read(proposal, "$.current.distanceKm")).doubleValue();
        double proposedKm = ((Number) JsonPath.read(proposal, "$.proposed.distanceKm")).doubleValue();
        double savingsPct = ((Number) JsonPath.read(proposal, "$.savingsPercent")).doubleValue();
        System.out.printf("zig-zag trip: current %.1f km -> proposed %.1f km (%.1f%% saved)%n",
                currentKm, proposedKm, savingsPct);
        assertThat(proposedKm).isLessThan(currentKm);
        assertThat(savingsPct).isGreaterThan(30.0);
        int version = JsonPath.read(proposal, "$.tripVersion");

        // A stale version is refused, and nothing moves.
        apply(trip.id(), COMPANY_A, proposed, version + 7, "OPTIMIZED").andExpect(status().isConflict());
        assertThat(sequenceSource(trip.id())).isNull();

        // Applied: the stops follow the proposal, the trip remembers what it saved, and it is audited.
        apply(trip.id(), COMPANY_A, proposed, version, "OPTIMIZED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stops[0].destinationId").value(trip.lineOrder().get(0)))
                .andExpect(jsonPath("$.stops[3].destinationId").value(trip.lineOrder().get(3)));
        assertThat(sequenceSource(trip.id())).isEqualTo("OPTIMIZED");
        assertThat(queryDouble("SELECT sequence_baseline_km - sequence_result_km FROM tms.trip WHERE id = '"
                + trip.id() + "'")).isGreaterThan(0);
        assertThat(queryLong("SELECT count(*) FROM tms.audit_event WHERE aggregate_type = 'TRIP'"
                + " AND action = 'UPDATE' AND aggregate_id = '" + trip.id() + "'"
                + " AND metadata LIKE '%STOP_SEQUENCE%' AND metadata LIKE '%OPTIMIZED%'")).isEqualTo(1);

        // Asked again, there is nothing better: the current order comes back, honestly unimproved.
        propose(trip.id(), COMPANY_A)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.improved").value(false))
                .andExpect(jsonPath("$.savingsKm").value(0.0))
                .andExpect(jsonPath("$.lastChange.source").value("OPTIMIZED"));
    }

    @Test
    @DisplayName("the route editor measures a hand-drafted order and saves it as MANUAL")
    void manualEditorPreviewsAndSaves() throws Exception {
        ZigZag trip = zigZagTrip("MAN");
        List<String> reversed = new ArrayList<>(trip.lineOrder()).reversed();

        String preview = mockMvc.perform(asPlanner(post(PLANNING + "/trips/" + trip.id()
                                + "/sequence-optimization/preview"), COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destinationIds\":" + json(reversed) + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.algorithm").value("MANUAL"))
                .andExpect(jsonPath("$.proposed.stops.length()").value(4))
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(preview, "$.proposed.destinationIds")).containsExactlyElementsOf(reversed);

        // A list that is not exactly the trip's stops is a 400, not a silent partial reorder.
        mockMvc.perform(asPlanner(post(PLANNING + "/trips/" + trip.id() + "/sequence-optimization/preview"),
                        COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destinationIds\":" + json(reversed.subList(0, 3)) + "}"))
                .andExpect(status().isBadRequest());

        int version = JsonPath.read(preview, "$.tripVersion");
        apply(trip.id(), COMPANY_A, reversed, version, "MANUAL").andExpect(status().isOk());
        assertThat(sequenceSource(trip.id())).isEqualTo("MANUAL");
    }

    @Test
    @DisplayName("another company cannot see, measure or resequence the trip (tenant isolation)")
    void anotherCompanyGetsNotFound() throws Exception {
        ZigZag trip = zigZagTrip("ISO");

        propose(trip.id(), COMPANY_B).andExpect(status().isNotFound());
        mockMvc.perform(asPlanner(post(PLANNING + "/trips/" + trip.id() + "/sequence-optimization/preview"),
                        COMPANY_B)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destinationIds\":" + json(trip.lineOrder()) + "}"))
                .andExpect(status().isNotFound());
        apply(trip.id(), COMPANY_B, trip.lineOrder(), 0, "OPTIMIZED").andExpect(status().isNotFound());

        assertThat(sequenceSource(trip.id())).isNull();
        assertThat(queryLong("SELECT count(*) FROM tms.audit_event WHERE aggregate_id = '" + trip.id()
                + "' AND metadata LIKE '%STOP_SEQUENCE%'")).isZero();
    }

    @Test
    @DisplayName("engines compared on one run: OPTIMIZED_VRP_V1 drives fewer km than HEURISTIC_V1, then applies in order")
    void comparesEnginesAndAppliesTheOptimisedPlan() throws Exception {
        LocalDate date = nextDate();
        String depot = location(COMPANY_A, "CMP-DEPOT", "ORIGIN", DEPOT[0], DEPOT[1]);
        // Two clusters, north-west and south, whose orders arrive interleaved.
        String[][] north = {{"-11.9900", "-77.0700"}, {"-11.9800", "-77.0800"}, {"-11.9700", "-77.0750"}};
        String[][] south = {{"-12.1500", "-77.0200"}, {"-12.1600", "-77.0100"}, {"-12.1700", "-77.0150"}};
        for (int i = 0; i < 3; i++) {
            order(COMPANY_A, depot, location(COMPANY_A, "CMP-N" + i, "DESTINATION", north[i][0], north[i][1]), date);
            order(COMPANY_A, depot, location(COMPANY_A, "CMP-S" + i, "DESTINATION", south[i][0], south[i][1]), date);
        }
        String carrier = insertReturningId("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type,"
                + " tax_id_value) VALUES ('" + COMPANY_A + "', 'RO-CARR', 'RO Carrier', 'RUC', '20100000777')");
        String type = insertReturningId("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg,"
                + " max_volume_m3, max_pallets) VALUES ('" + COMPANY_A + "', 'RO-TYPE', 'RO type', 350, 40, 20)");
        for (int i = 1; i <= 2; i++) {
            insertReturningId("INSERT INTO tms.vehicle (company_id, code, license_plate, carrier_id, vehicle_type_id)"
                    + " VALUES ('" + COMPANY_A + "', 'RO-VEH-" + i + "', 'RO-PLT-" + i + "', '" + carrier + "', '"
                    + type + "')");
        }
        String runId = newRun(depot, date);

        String comparison = mockMvc.perform(asPlanner(get(PLANNING + "/runs/" + runId + "/auto-plan/comparison"),
                        COMPANY_A).param("engines", "HEURISTIC_V1,OPTIMIZED_VRP_V1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baselineEngine").value("HEURISTIC_V1"))
                .andExpect(jsonPath("$.engines.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        double heuristicKm = ((Number) JsonPath.read(comparison, "$.engines[0].totalDistanceKm")).doubleValue();
        double optimizedKm = ((Number) JsonPath.read(comparison, "$.engines[1].totalDistanceKm")).doubleValue();
        System.out.printf("two clusters: HEURISTIC_V1 %.1f km, OPTIMIZED_VRP_V1 %.1f km%n", heuristicKm, optimizedKm);
        assertThat(optimizedKm).isLessThan(heuristicKm);
        assertThat(JsonPath.<Integer>read(comparison, "$.engines[1].plannedOrders")).isEqualTo(6);

        // Another company's planner cannot compare this run.
        mockMvc.perform(asPlanner(get(PLANNING + "/runs/" + runId + "/auto-plan/comparison"), COMPANY_B))
                .andExpect(status().isNotFound());

        mockMvc.perform(asPlanner(post(PLANNING + "/runs/" + runId + "/auto-plan"), COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":0,\"engine\":\"OPTIMIZED_VRP_V1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.engine").value("OPTIMIZED_VRP_V1"))
                .andExpect(jsonPath("$.created.length()").value(2))
                .andExpect(jsonPath("$.unplanned.length()").value(0));
    }

    @Test
    @DisplayName("fleet simulation (ADR-040): baseline first, every scenario measured, nothing written, tenant-scoped")
    void simulatesFleetsWithoutWritingAnything() throws Exception {
        LocalDate date = nextDate();
        String depot = location(COMPANY_A, "SIM-DEPOT", "ORIGIN", DEPOT[0], DEPOT[1]);
        String secondDepot = location(COMPANY_A, "SIM-CALLAO", "ORIGIN", "-12.0508", "-77.1181");
        String[][] stops = {{"-11.9900", "-77.0700"}, {"-11.9800", "-77.0800"}, {"-12.1500", "-77.0200"},
            {"-12.1600", "-77.0100"}, {"-12.0500", "-77.1000"}, {"-12.0600", "-77.1100"}};
        for (int i = 0; i < stops.length; i++) {
            order(COMPANY_A, depot, location(COMPANY_A, "SIM-D" + i, "DESTINATION", stops[i][0], stops[i][1]), date);
        }
        String carrier = insertReturningId("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type,"
                + " tax_id_value) VALUES ('" + COMPANY_A + "', 'SIM-CARR', 'SIM Carrier', 'RUC', '20100000888')");
        String type = insertReturningId("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg,"
                + " max_volume_m3, max_pallets) VALUES ('" + COMPANY_A + "', 'SIM-TYPE', 'SIM type', 350, 40, 20)");
        for (int i = 1; i <= 2; i++) {
            insertReturningId("INSERT INTO tms.vehicle (company_id, code, license_plate, carrier_id, vehicle_type_id)"
                    + " VALUES ('" + COMPANY_A + "', 'SIM-VEH-" + i + "', 'SIM-PLT-" + i + "', '" + carrier + "', '"
                    + type + "')");
        }
        String runId = newRun(depot, date);
        String body = "{\"scenarios\":[{\"kind\":\"FLEET_SIZE\",\"vehicles\":1},{\"kind\":\"FLEET_SIZE\",\"vehicles\":4},"
                + "{\"kind\":\"WIDER_WINDOWS\",\"windowMinutes\":30},"
                + "{\"kind\":\"SECOND_DEPOT\",\"depotId\":\"" + secondDepot + "\",\"vehiclesAtDepot\":1}]}";

        String response = mockMvc.perform(asPlanner(post(PLANNING + "/runs/" + runId + "/fleet-simulation"), COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baselineId").value("S0"))
                .andExpect(jsonPath("$.scenarios.length()").value(5))
                .andExpect(jsonPath("$.scenarios[0].kind").value("CURRENT_FLEET"))
                .andExpect(jsonPath("$.scenarios[2].fleetSize").value(4))
                .andExpect(jsonPath("$.scenarios[2].virtualVehicles").value(2))
                .andExpect(jsonPath("$.scenarios[4].depotCode").value("SIM-CALLAO"))
                .andReturn().getResponse().getContentAsString();
        List<String> statuses = JsonPath.read(response, "$.scenarios[*].status");
        assertThat(statuses).containsOnly("SOLVED");
        assertThat(JsonPath.<String>read(response, "$.recommendedId")).isNotNull();
        assertThat(JsonPath.<Integer>read(response, "$.scenarios[0].plannedOrders")
                + JsonPath.<Integer>read(response, "$.scenarios[0].unplannedOrders")).isEqualTo(6);

        // A simulation is a question: no trip was written for this run.
        assertThat(queryLong("SELECT count(*) FROM tms.trip WHERE planning_run_id = '" + runId + "'")).isZero();
        // Another company's planner cannot simulate this run.
        mockMvc.perform(asPlanner(post(PLANNING + "/runs/" + runId + "/fleet-simulation"), COMPANY_B)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound());
        // An empty request is refused.
        mockMvc.perform(asPlanner(post(PLANNING + "/runs/" + runId + "/fleet-simulation"), COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"scenarios\":[]}"))
                .andExpect(status().isBadRequest());
    }

    // --- fixture ----------------------------------------------------------------------

    private record ZigZag(String id, List<String> lineOrder) {
    }

    /** Four stops on a line, assigned D4, D1, D3, D2; {@code lineOrder} is D1..D4. */
    private ZigZag zigZagTrip(String prefix) throws Exception {
        LocalDate date = nextDate();
        String depot = location(COMPANY_A, prefix + "-DEPOT", "ORIGIN", DEPOT[0], DEPOT[1]);
        List<String> destinations = new ArrayList<>();
        List<String> orders = new ArrayList<>();
        for (int i = 0; i < LINE.length; i++) {
            String destination = location(COMPANY_A, prefix + "-D" + (i + 1), "DESTINATION", LINE[i][0], LINE[i][1]);
            destinations.add(destination);
            orders.add(order(COMPANY_A, depot, destination, date));
        }
        String runId = newRun(depot, date);
        String response = mockMvc.perform(asPlanner(post(PLANNING + "/runs/" + runId + "/trips"), COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String tripId = JsonPath.read(response, "$.trip.id");
        for (int index : new int[] {3, 0, 2, 1}) {
            mockMvc.perform(asPlanner(post(PLANNING + "/trips/" + tripId + "/assignments"), COMPANY_A)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"orderId\":\"" + orders.get(index) + "\"}"))
                    .andExpect(status().isOk());
        }
        return new ZigZag(tripId, destinations);
    }

    private String newRun(String originId, LocalDate date) throws Exception {
        String response = mockMvc.perform(asPlanner(post(PLANNING + "/runs"), COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"originId\":\"" + originId + "\",\"planningDate\":\"" + date + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.run.id");
    }

    private ResultActions propose(String tripId, UUID companyId) throws Exception {
        return mockMvc.perform(asPlanner(post(PLANNING + "/trips/" + tripId + "/sequence-optimization"), companyId));
    }

    private ResultActions apply(String tripId, UUID companyId, List<String> order, int version, String source)
            throws Exception {
        return mockMvc.perform(asPlanner(post(PLANNING + "/trips/" + tripId + "/sequence-optimization/apply"),
                        companyId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"destinationIds\":" + json(order) + ",\"version\":" + version + ",\"source\":\""
                        + source + "\"}"));
    }

    private MockHttpServletRequestBuilder asPlanner(MockHttpServletRequestBuilder builder, UUID companyId) {
        return builder.header("Authorization", "Bearer " + plannerToken)
                .header(ApiHeaders.COMPANY_ID, companyId.toString());
    }

    private static String json(List<String> ids) {
        return ids.stream().map(id -> "\"" + id + "\"").collect(java.util.stream.Collectors.joining(",", "[", "]"));
    }

    private static LocalDate nextDate() {
        return LocalDate.of(2026, 12, 1).plusDays(SEQUENCE.incrementAndGet());
    }

    private static String location(UUID companyId, String code, String role, String latitude, String longitude) {
        String id = insertReturningId("INSERT INTO tms.location (company_id, code, name, latitude, longitude)"
                + " VALUES ('" + companyId + "', '" + code + "', '" + code + " name', " + latitude + ", "
                + longitude + ")");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + id + "', '" + role + "')");
        return id;
    }

    private static String order(UUID companyId, String originId, String destinationId, LocalDate serviceDate) {
        return insertReturningId("INSERT INTO tms.transport_order (company_id, order_number, origin_id,"
                + " destination_id, service_date, status, total_weight_kg, total_volume_m3, total_pallets) VALUES ('"
                + companyId + "', 'TO-RO-" + String.format(java.util.Locale.ROOT, "%06d", SEQUENCE.incrementAndGet())
                + "', '" + originId + "', '" + destinationId + "', '" + serviceDate
                + "', 'READY_FOR_PLANNING', 100, 1, 1)");
    }

    private static String sequenceSource(String tripId) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl);
                var statement = connection.createStatement();
                var resultSet = statement.executeQuery(
                        "SELECT sequence_source FROM tms.trip WHERE id = '" + tripId + "'")) {
            resultSet.next();
            return resultSet.getString(1);
        } catch (SQLException failed) {
            throw new IllegalStateException(failed);
        }
    }

    private static String insertReturningId(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl);
                var statement = connection.createStatement();
                var resultSet = statement.executeQuery(sql + " RETURNING id")) {
            resultSet.next();
            return resultSet.getString(1);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not seed the route optimisation fixture", failed);
        }
    }

    private static long queryLong(String sql) {
        return (long) queryDouble(sql);
    }

    private static double queryDouble(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl);
                var statement = connection.createStatement();
                var resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getDouble(1);
        } catch (SQLException failed) {
            throw new IllegalStateException(failed);
        }
    }

    private static void execute(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl);
                var statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not seed the route optimisation fixture", failed);
        }
    }
}
