package com.ebim.tms.planning.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.TestJwts;
import com.jayway.jsonpath.JsonPath;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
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
 * ADR-045 end to end: the driver's route on a map (scoped exactly as every portal read - another driver's
 * trip is a 404), the preview that writes nothing, FREE (applied at once through the office's en-route path,
 * source DRIVER, version bumped, ETAs re-stamped, the office told in the chat), the refusals with their own
 * codes (stale version, changed pending set, not on the road, DISABLED, a malformed list), the idempotent
 * replay, APPROVAL (a proposal the office approves - applied - or rejects with a reason), and the RLS
 * boundary of the proposal table.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DriverStopReorderIntegrationTest.Overrides.class)
class DriverStopReorderIntegrationTest {

    private static final String PLANNING = "/api/v1/planning";
    private static final String TRIPS = PLANNING + "/trips";
    private static final String PORTAL = "/api/v1/portal/trips";
    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    private static final UUID ORGANIZATION = UUID.fromString("97979797-0000-4000-8000-000000000001");
    private static final UUID COMPANY = UUID.fromString("97979797-0000-4000-8000-0000000000c1");
    private static final UUID OTHER_COMPANY = UUID.fromString("97979797-0000-4000-8000-0000000000c2");
    private static final UUID ADMIN_AUTH = UUID.fromString("97979797-0000-4000-8000-0000000000e1");
    private static final UUID OPERATOR_AUTH = UUID.fromString("97979797-0000-4000-8000-0000000000e2");
    private static final UUID DRIVER_ONE_AUTH = UUID.fromString("97979797-0000-4000-8000-0000000000e3");
    private static final UUID DRIVER_TWO_AUTH = UUID.fromString("97979797-0000-4000-8000-0000000000e4");

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private static String jdbcUrl;
    private static String origin;
    private static String near;
    private static String middle;
    private static String far;
    private static String carrier;
    private static String driverOne;
    private static String driverTwo;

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
    static void properties(DynamicPropertyRegistry registry) {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_driver_stop_reorder");
        seed();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    private static void seed() {
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%1$s', 'RDR-ORG', 'Reorder Org');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%2$s', '%1$s', 'RDR-A', 'Reorder Company', 'America/Lima'),
                    ('%4$s', '%1$s', 'RDR-B', 'Other Company', 'America/Lima');
                INSERT INTO tms.company_settings (company_id, dispatch_confirmation_mode) VALUES ('%2$s', 'MANUAL');
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES
                    ('%3$s', 'rdr.admin@example.invalid', 'Office Admin');
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%1$s', '%2$s' FROM tms.app_user WHERE email = 'rdr.admin@example.invalid';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = 'rdr.admin@example.invalid'
                JOIN tms.role r ON r.code = 'COMPANY_ADMIN';
                """.formatted(ORGANIZATION, COMPANY, ADMIN_AUTH, OTHER_COMPANY));
        origin = insertReturningId("INSERT INTO tms.location (company_id, code, name, latitude, longitude) VALUES ('"
                + COMPANY + "', 'CD-RDR', 'CD Reorden', -12.000000, -77.000000)");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + origin + "', 'ORIGIN')");
        near = destination("CERCA", "Cliente Cerca", "-12.050000");
        middle = destination("MEDIO", "Cliente Medio", "-12.120000");
        far = destination("LEJOS", "Cliente Lejos", "-12.200000");
        execute("UPDATE tms.location SET contact_name = 'Rosa', contact_phone = '+51 987 654 321' WHERE id = '"
                + near + "'");
        carrier = insertReturningId("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type,"
                + " tax_id_value) VALUES ('" + COMPANY + "', 'TRRD', 'Transportes Reorden', 'RUC', '20100000019')");
        driverOne = driver("CH-01", "Pedro", "50505051");
        driverTwo = driver("CH-02", "Juan", "50505052");
        carrierLogin(OPERATOR_AUTH, "operador.rdr@example.invalid", null, "CARRIER_OPERATOR");
        carrierLogin(DRIVER_ONE_AUTH, "chofer.uno.rdr@example.invalid", driverOne, "CARRIER_DRIVER");
        carrierLogin(DRIVER_TWO_AUTH, "chofer.dos.rdr@example.invalid", driverTwo, "CARRIER_DRIVER");
    }

    private static String destination(String code, String name, String latitude) {
        String id = insertReturningId("INSERT INTO tms.location (company_id, code, name, latitude, longitude)"
                + " VALUES ('" + COMPANY + "', '" + code + "', '" + name + "', " + latitude + ", -77.000000)");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + id + "', 'DESTINATION')");
        return id;
    }

    private static String driver(String code, String name, String document) {
        return insertReturningId("INSERT INTO tms.driver (company_id, code, first_name, last_name, document_type,"
                + " document_number, license_number, carrier_id) VALUES ('" + COMPANY + "', '" + code + "', '" + name
                + "', 'Quispe', 'DNI', '" + document + "', 'Q" + document + "', '" + carrier + "')");
    }

    private static void carrierLogin(UUID auth, String email, String driverId, String role) {
        execute("""
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES ('%1$s', '%2$s', '%2$s');
                INSERT INTO tms.membership (app_user_id, organization_id, company_id, carrier_id, driver_id)
                SELECT id, '%3$s', '%4$s', '%5$s', %6$s FROM tms.app_user WHERE email = '%2$s';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = '%2$s'
                JOIN tms.role r ON r.code = '%7$s';
                """.formatted(auth, email, ORGANIZATION, COMPANY, carrier,
                driverId == null ? "NULL" : "'" + driverId + "'", role));
    }

    // -----------------------------------------------------------------------------------------

    @Test
    @DisplayName("route: the driver and the operator read it; another driver gets 404; before dispatch nothing moves")
    void routeIsScopedLikeEveryPortalRead() throws Exception {
        String trip = confirmedTrip(driverOne);
        String theirs = confirmedTrip(driverTwo);

        asUser(DRIVER_ONE_AUTH, get(PORTAL + "/" + trip + "/route")).andExpect(status().isOk())
                .andExpect(jsonPath("$.phase").value("UPCOMING"))
                .andExpect(jsonPath("$.origin.name").value("CD Reorden"))
                .andExpect(jsonPath("$.stops.length()").value(3))
                .andExpect(jsonPath("$.stops[0].locationName").value("Cliente Lejos"))
                .andExpect(jsonPath("$.stops[0].movable").value(false))
                .andExpect(jsonPath("$.legs.length()").value(3))
                .andExpect(jsonPath("$.legs[0].fromStopId").doesNotExist())
                .andExpect(jsonPath("$.legs[0].provenance").value("ESTIMATE"))
                .andExpect(jsonPath("$.provenance").value("ESTIMATE"))
                // The default routing provider draws no street: the app draws straight lines.
                .andExpect(jsonPath("$.geometry").doesNotExist())
                .andExpect(jsonPath("$.reorder.mode").value("FREE"))
                .andExpect(jsonPath("$.reorder.allowed").value(false))
                .andExpect(jsonPath("$.reorder.blockers[0]").value("NOT_ON_ROAD"));
        asUser(OPERATOR_AUTH, get(PORTAL + "/" + theirs + "/route")).andExpect(status().isOk());
        asUser(DRIVER_ONE_AUTH, get(PORTAL + "/" + theirs + "/route")).andExpect(status().isNotFound());
        asUser(DRIVER_ONE_AUTH, post(PORTAL + "/" + theirs + "/stop-sequence/preview")
                .contentType(MediaType.APPLICATION_JSON).content(stopsBody(theirs, List.of(near, middle, far), null)))
                .andExpect(status().isNotFound());

        // Before dispatch the order is the office's (ADR-013 section 9).
        asUser(DRIVER_ONE_AUTH, reorder(trip, UUID.randomUUID().toString(), List.of(near, middle, far)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("stop-reorder-not-on-road"));
        asUser(DRIVER_ONE_AUTH, post(PORTAL + "/" + trip + "/stop-sequence/preview")
                .contentType(MediaType.APPLICATION_JSON).content(stopsBody(trip, List.of(near, middle, far), null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("stop-reorder-not-on-road"));

        start(trip);
        asUser(DRIVER_ONE_AUTH, get(PORTAL + "/" + trip + "/route")).andExpect(status().isOk())
                .andExpect(jsonPath("$.phase").value("ON_ROAD"))
                .andExpect(jsonPath("$.start.source").isNotEmpty())
                .andExpect(jsonPath("$.stops[0].movable").value(true))
                .andExpect(jsonPath("$.stops[0].eta.basis").value("LIVE"))
                .andExpect(jsonPath("$.stops[2].contactPhone").value("+51 987 654 321"))
                .andExpect(jsonPath("$.reorder.allowed").value(true))
                .andExpect(jsonPath("$.reorder.blockers.length()").value(0));
    }

    @Test
    @DisplayName("FREE: the preview writes nothing; saving applies it as DRIVER, bumps the version, re-stamps ETAs and"
            + " tells the office; refusals and the replay")
    void freeReorder() throws Exception {
        String trip = confirmedTrip(driverOne);
        start(trip);
        String versionBefore = version(trip);
        String etasBefore = value("SELECT string_agg(coalesce(eta_calculated_at::text, '-'), ',' ORDER BY sequence)"
                + " FROM tms.trip_stop WHERE trip_id = '" + trip + "'");

        // Assigned far, middle, near: from the depot in the north the driver goes near first.
        asUser(DRIVER_ONE_AUTH, post(PORTAL + "/" + trip + "/stop-sequence/preview")
                .contentType(MediaType.APPLICATION_JSON).content(stopsBody(trip, List.of(near, middle, far), null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.changed").value(true))
                .andExpect(jsonPath("$.requiresApproval").value(false))
                .andExpect(jsonPath("$.before.stops.length()").value(3))
                .andExpect(jsonPath("$.after.stops[0].stopId").value(stopOf(trip, near)))
                .andExpect(jsonPath("$.after.stops[0].sequence").value(1))
                .andExpect(jsonPath("$.after.stops[0].etaArrivalAt").isNotEmpty())
                .andExpect(jsonPath("$.provenance").value("ESTIMATE"));
        double deltaKm = ((Number) JsonPath.read(asUser(DRIVER_ONE_AUTH, post(PORTAL + "/" + trip
                + "/stop-sequence/preview").contentType(MediaType.APPLICATION_JSON)
                .content(stopsBody(trip, List.of(near, middle, far), null)))
                .andReturn().getResponse().getContentAsString(), "$.deltaKm")).doubleValue();
        assertThat(deltaKm).isNegative();
        // The preview wrote nothing.
        assertThat(version(trip)).isEqualTo(versionBefore);
        assertThat(value("SELECT coalesce(sequence_source, '-') FROM tms.trip WHERE id = '" + trip + "'")).isEqualTo("-");
        assertThat(value("SELECT count(*) FROM tms.trip_message WHERE trip_id = '" + trip + "'")).isEqualTo("0");

        // Malformed lists are 400; a list that is not today's pending set is the trip having moved on.
        asUser(DRIVER_ONE_AUTH, reorderRaw(trip, UUID.randomUUID().toString(),
                "[\"" + stopOf(trip, near) + "\",\"" + stopOf(trip, near) + "\",\"" + stopOf(trip, far) + "\"]",
                versionBefore)).andExpect(status().isBadRequest());
        asUser(DRIVER_ONE_AUTH, reorderRaw(trip, UUID.randomUUID().toString(),
                "[\"" + UUID.randomUUID() + "\",\"" + stopOf(trip, middle) + "\",\"" + stopOf(trip, far) + "\"]",
                versionBefore)).andExpect(status().isBadRequest());
        asUser(DRIVER_ONE_AUTH, reorderRaw(trip, UUID.randomUUID().toString(),
                "[\"" + stopOf(trip, near) + "\",\"" + stopOf(trip, far) + "\"]", versionBefore))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("stop-sequence-changed"));
        // A stale version.
        asUser(DRIVER_ONE_AUTH, reorderRaw(trip, UUID.randomUUID().toString(), idsOf(trip, List.of(near, middle, far)),
                String.valueOf(Long.parseLong(versionBefore) - 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("stop-sequence-changed"));
        // Without a key.
        asUser(DRIVER_ONE_AUTH, put(PORTAL + "/" + trip + "/stop-sequence").contentType(MediaType.APPLICATION_JSON)
                .content(stopsBody(trip, List.of(near, middle, far), versionBefore)))
                .andExpect(status().isBadRequest());

        String key = UUID.randomUUID().toString();
        asUser(DRIVER_ONE_AUTH, reorder(trip, key, List.of(near, middle, far))).andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("APPLIED"))
                .andExpect(jsonPath("$.route.sequenceSource").value("DRIVER"))
                .andExpect(jsonPath("$.route.stops[0].locationName").value("Cliente Cerca"))
                .andExpect(jsonPath("$.route.stops[2].locationName").value("Cliente Lejos"));

        assertThat(value("SELECT string_agg(destination_id::text, ',' ORDER BY sequence) FROM tms.trip_stop WHERE"
                + " trip_id = '" + trip + "'")).isEqualTo(near + "," + middle + "," + far);
        assertThat(value("SELECT sequence_source FROM tms.trip WHERE id = '" + trip + "'")).isEqualTo("DRIVER");
        String versionAfter = version(trip);
        assertThat(Long.parseLong(versionAfter)).isGreaterThan(Long.parseLong(versionBefore));
        assertThat(value("SELECT string_agg(coalesce(eta_calculated_at::text, '-'), ',' ORDER BY sequence)"
                + " FROM tms.trip_stop WHERE trip_id = '" + trip + "'")).isNotEqualTo(etasBefore);
        assertThat(value("SELECT count(*) FROM tms.trip_stop WHERE trip_id = '" + trip
                + "' AND eta_arrival_at IS NOT NULL")).isEqualTo("3");
        assertThat(value("SELECT count(*) FROM tms.trip_message m JOIN tms.app_user u ON u.id = m.author_app_user_id"
                + " WHERE m.trip_id = '" + trip + "' AND m.author_side = 'CARRIER'"
                + " AND u.email = 'chofer.uno.rdr@example.invalid' AND m.body LIKE 'Reordené mis paradas pendientes%'"))
                .isEqualTo("1");
        assertThat(value("SELECT count(*) FROM tms.audit_event WHERE aggregate_id = '" + trip
                + "' AND action = 'UPDATE' AND metadata LIKE '%EN_ROUTE%' AND metadata LIKE '%DRIVER%'"))
                .isEqualTo("1");
        // The office sees the driver's message in its inbox.
        asUser(ADMIN_AUTH, get(TRIPS + "/" + trip + "/messages")).andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));
        asUser(ADMIN_AUTH, get(TRIPS + "/" + trip + "/stop-sequence-proposals")).andExpect(status().isOk())
                .andExpect(jsonPath("$.sequenceSource").value("DRIVER"))
                .andExpect(jsonPath("$.proposals.length()").value(0));

        // The same key again: answered, nothing recorded twice.
        asUser(DRIVER_ONE_AUTH, reorderRaw(trip, key, idsOf(trip, List.of(far, middle, near)), versionAfter))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("REPLAYED"));
        assertThat(version(trip)).isEqualTo(versionAfter);
        assertThat(value("SELECT count(*) FROM tms.trip_message WHERE trip_id = '" + trip + "'")).isEqualTo("1");
        // ...and on another action it is a client bug.
        asUser(DRIVER_ONE_AUTH, post(PORTAL + "/" + trip + "/stops/" + stopOf(trip, near) + "/arrive")
                .header(ApiHeaders.IDEMPOTENCY_KEY, key).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("idempotency-key-reused"));

        // Once a stop is reached, it is fixed in front; the rest still move.
        asUser(DRIVER_ONE_AUTH, post(PORTAL + "/" + trip + "/stops/" + stopOf(trip, near) + "/arrive")
                .header(ApiHeaders.IDEMPOTENCY_KEY, UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        asUser(DRIVER_ONE_AUTH, reorder(trip, UUID.randomUUID().toString(), List.of(near, far, middle)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("stop-sequence-changed"));
        asUser(DRIVER_ONE_AUTH, reorder(trip, UUID.randomUUID().toString(), List.of(far, middle)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("APPLIED"))
                .andExpect(jsonPath("$.route.stops[0].locationName").value("Cliente Cerca"))
                .andExpect(jsonPath("$.route.stops[0].movable").value(false))
                .andExpect(jsonPath("$.route.stops[1].locationName").value("Cliente Lejos"));
    }

    @Test
    @DisplayName("DISABLED: 409 stop-reorder-disabled, and the route says why")
    void disabled() throws Exception {
        String trip = confirmedTrip(driverOne);
        start(trip);
        asUser(ADMIN_AUTH, put("/api/v1/admin/companies/current/driver-app").contentType(MediaType.APPLICATION_JSON)
                .content("{\"loadCheckMode\":\"OPTIONAL\",\"driverStopReorder\":\"DISABLED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.driverStopReorder").value("DISABLED"))
                .andExpect(jsonPath("$.driverCanStartTrip").value(true));
        try {
            asUser(DRIVER_ONE_AUTH, get(PORTAL + "/" + trip + "/route")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.reorder.mode").value("DISABLED"))
                    .andExpect(jsonPath("$.reorder.allowed").value(false))
                    .andExpect(jsonPath("$.reorder.blockers[0]").value("DISABLED"));
            asUser(DRIVER_ONE_AUTH, reorder(trip, UUID.randomUUID().toString(), List.of(near, middle, far)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("stop-reorder-disabled"));
            assertThat(value("SELECT coalesce(sequence_source, '-') FROM tms.trip WHERE id = '" + trip + "'"))
                    .isEqualTo("-");
        } finally {
            asUser(ADMIN_AUTH, put("/api/v1/admin/companies/current/driver-app")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"loadCheckMode\":\"OPTIONAL\",\"driverStopReorder\":\"FREE\"}"))
                    .andExpect(status().isOk());
        }
    }

    @Test
    @DisplayName("APPROVAL: the driver proposes, a newer proposal supersedes, the office approves (applied as DRIVER)"
            + " or rejects with a reason; RLS keeps proposals to their trip's driver")
    void approvalFlow() throws Exception {
        String trip = confirmedTrip(driverOne);
        start(trip);
        execute("UPDATE tms.company_settings SET driver_stop_reorder = 'APPROVAL' WHERE company_id = '" + COMPANY + "'");
        try {
            String first = JsonPath.read(asUser(DRIVER_ONE_AUTH, reorder(trip, UUID.randomUUID().toString(),
                    List.of(middle, near, far))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.outcome").value("PROPOSED"))
                    .andExpect(jsonPath("$.route.reorder.requiresApproval").value(true))
                    .andExpect(jsonPath("$.route.reorder.proposal.status").value("PENDING"))
                    .andReturn().getResponse().getContentAsString(), "$.proposalId");
            // Nothing moved yet.
            assertThat(value("SELECT coalesce(sequence_source, '-') FROM tms.trip WHERE id = '" + trip + "'"))
                    .isEqualTo("-");
            String second = JsonPath.read(asUser(DRIVER_ONE_AUTH, reorder(trip, UUID.randomUUID().toString(),
                    List.of(near, middle, far))).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(), "$.proposalId");
            assertThat(value("SELECT status FROM tms.stop_sequence_proposal WHERE id = '" + first + "'"))
                    .isEqualTo("SUPERSEDED");
            assertThat(value("SELECT count(*) FROM tms.trip_message WHERE trip_id = '" + trip
                    + "' AND author_side = 'CARRIER' AND body LIKE 'Propongo un nuevo orden%'")).isEqualTo("2");

            // RLS: the proposal is visible to its trip's driver and the office, never to another driver/tenant.
            assertThat(asRuntimeRole(COMPANY, carrier, driverOne,
                    "SELECT count(*) FROM tms.stop_sequence_proposal WHERE trip_id = '" + trip + "'")).isEqualTo("2");
            assertThat(asRuntimeRole(COMPANY, carrier, driverTwo,
                    "SELECT count(*) FROM tms.stop_sequence_proposal WHERE trip_id = '" + trip + "'")).isEqualTo("0");
            assertThat(asRuntimeRole(COMPANY, null, null,
                    "SELECT count(*) FROM tms.stop_sequence_proposal WHERE trip_id = '" + trip + "'")).isEqualTo("2");
            assertThat(asRuntimeRole(OTHER_COMPANY, null, null,
                    "SELECT count(*) FROM tms.stop_sequence_proposal WHERE trip_id = '" + trip + "'")).isEqualTo("0");
            assertThat(rowsWrittenAsRuntimeRole(COMPANY, carrier, driverTwo,
                    "UPDATE tms.stop_sequence_proposal SET status = 'SUPERSEDED', decided_at = now() WHERE trip_id = '"
                            + trip + "'")).isZero();

            asUser(ADMIN_AUTH, get(TRIPS + "/" + trip + "/stop-sequence-proposals")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.proposals.length()").value(2))
                    .andExpect(jsonPath("$.proposals[0].id").value(second))
                    .andExpect(jsonPath("$.proposals[0].status").value("PENDING"))
                    .andExpect(jsonPath("$.proposals[0].applicable").value(true))
                    .andExpect(jsonPath("$.proposals[0].stops[0].locationName").value("Cliente Cerca"))
                    .andExpect(jsonPath("$.proposals[1].status").value("SUPERSEDED"));
            // A carrier user is not the office.
            asUser(OPERATOR_AUTH, post(TRIPS + "/" + trip + "/stop-sequence-proposals/" + second + "/approve")
                    .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());

            asUser(ADMIN_AUTH, post(TRIPS + "/" + trip + "/stop-sequence-proposals/" + second + "/approve")
                    .contentType(MediaType.APPLICATION_JSON).content("{\"version\":" + version(trip) + "}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.sequenceSource").value("DRIVER"))
                    .andExpect(jsonPath("$.proposals[0].status").value("APPROVED"))
                    .andExpect(jsonPath("$.proposals[0].decidedByName").value("Office Admin"));
            assertThat(value("SELECT string_agg(destination_id::text, ',' ORDER BY sequence) FROM tms.trip_stop WHERE"
                    + " trip_id = '" + trip + "'")).isEqualTo(near + "," + middle + "," + far);
            assertThat(value("SELECT sequence_source FROM tms.trip WHERE id = '" + trip + "'")).isEqualTo("DRIVER");
            assertThat(value("SELECT count(*) FROM tms.trip_message WHERE trip_id = '" + trip
                    + "' AND author_side = 'OFFICE' AND body LIKE 'La oficina aprobó el orden que propusiste%'"))
                    .isEqualTo("1");
            asUser(ADMIN_AUTH, post(TRIPS + "/" + trip + "/stop-sequence-proposals/" + second + "/approve")
                    .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("stop-reorder-proposal-closed"));

            // A third proposal, rejected with a reason the driver reads.
            String third = JsonPath.read(asUser(DRIVER_ONE_AUTH, reorder(trip, UUID.randomUUID().toString(),
                    List.of(far, middle, near))).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(), "$.proposalId");
            asUser(ADMIN_AUTH, post(TRIPS + "/" + trip + "/stop-sequence-proposals/" + third + "/reject")
                    .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"  \"}"))
                    .andExpect(status().isBadRequest());
            asUser(ADMIN_AUTH, post(TRIPS + "/" + trip + "/stop-sequence-proposals/" + third + "/reject")
                    .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"El cliente Lejos cierra a las 11\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.proposals[0].status").value("REJECTED"));
            asUser(DRIVER_ONE_AUTH, get(PORTAL + "/" + trip + "/route")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.reorder.proposal.id").value(third))
                    .andExpect(jsonPath("$.reorder.proposal.status").value("REJECTED"))
                    .andExpect(jsonPath("$.reorder.proposal.decisionReason").value("El cliente Lejos cierra a las 11"))
                    .andExpect(jsonPath("$.stops[0].locationName").value("Cliente Cerca"));
            assertThat(value("SELECT count(*) FROM tms.trip_message WHERE trip_id = '" + trip
                    + "' AND author_side = 'OFFICE' AND body LIKE 'La oficina rechazó%'")).isEqualTo("1");

            // A proposal made stale by the road: approving it is refused, not applied.
            String fourth = JsonPath.read(asUser(DRIVER_ONE_AUTH, reorder(trip, UUID.randomUUID().toString(),
                    List.of(middle, near, far))).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(), "$.proposalId");
            asUser(DRIVER_ONE_AUTH, post(PORTAL + "/" + trip + "/stops/" + stopOf(trip, near) + "/arrive")
                    .header(ApiHeaders.IDEMPOTENCY_KEY, UUID.randomUUID().toString())
                    .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isOk());
            asUser(ADMIN_AUTH, get(TRIPS + "/" + trip + "/stop-sequence-proposals")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.proposals[0].id").value(fourth))
                    .andExpect(jsonPath("$.proposals[0].applicable").value(false));
            asUser(ADMIN_AUTH, post(TRIPS + "/" + trip + "/stop-sequence-proposals/" + fourth + "/approve")
                    .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("stop-sequence-changed"));
            assertThat(value("SELECT status FROM tms.stop_sequence_proposal WHERE id = '" + fourth + "'"))
                    .isEqualTo("PENDING");
        } finally {
            execute("UPDATE tms.company_settings SET driver_stop_reorder = 'FREE' WHERE company_id = '" + COMPANY + "'");
        }
    }

    // -----------------------------------------------------------------------------------------

    /** A trip of three orders - far, middle, near, in that assignment order - confirmed for {@code driverId}. */
    private String confirmedTrip(String driverId) throws Exception {
        LocalDate date = LocalDate.now(LIMA).plusDays(1 + SEQUENCE.incrementAndGet() % 60);
        List<String> orders = List.of(order(far, date), order(middle, date), order(near, date));
        String run = newRun(date);
        String trip = newTrip(run, date);
        for (String order : orders) {
            asAdmin(post(TRIPS + "/" + trip + "/assignments").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"orderId\":\"" + order + "\"}")).andExpect(status().isOk());
        }
        asAdmin(put(TRIPS + "/" + trip + "/driver").contentType(MediaType.APPLICATION_JSON)
                .content("{\"driverId\":\"" + driverId + "\",\"version\":" + version(trip) + "}"))
                .andExpect(status().isOk());
        asAdmin(post(PLANNING + "/runs/" + run + "/confirm").contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}")).andExpect(status().isOk());
        assertThat(value("SELECT status FROM tms.trip WHERE id = '" + trip + "'")).isEqualTo("CONFIRMED");
        return trip;
    }

    /** The driver starts the trip (ADR-044): it is on the road. */
    private void start(String trip) throws Exception {
        asUser(DRIVER_ONE_AUTH, post(PORTAL + "/" + trip + "/start")
                .header(ApiHeaders.IDEMPOTENCY_KEY, UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        assertThat(value("SELECT status FROM tms.trip WHERE id = '" + trip + "'")).isEqualTo("IN_TRANSIT");
    }

    private AbstractMockHttpServletRequestBuilder<?> reorder(String trip, String key, List<String> destinations) {
        return reorderRaw(trip, key, idsOf(trip, destinations), version(trip));
    }

    private AbstractMockHttpServletRequestBuilder<?> reorderRaw(String trip, String key, String idsJson,
            String tripVersion) {
        return put(PORTAL + "/" + trip + "/stop-sequence").header(ApiHeaders.IDEMPOTENCY_KEY, key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"stopIds\":" + idsJson + ",\"tripVersion\":" + tripVersion + "}");
    }

    private static String stopsBody(String trip, List<String> destinations, String tripVersion) {
        return "{\"stopIds\":" + idsOf(trip, destinations)
                + (tripVersion == null ? "" : ",\"tripVersion\":" + tripVersion) + "}";
    }

    private static String idsOf(String trip, List<String> destinations) {
        return destinations.stream().map(destination -> "\"" + stopOf(trip, destination) + "\"")
                .collect(java.util.stream.Collectors.joining(",", "[", "]"));
    }

    private static String stopOf(String trip, String destination) {
        return value("SELECT id FROM tms.trip_stop WHERE trip_id = '" + trip + "' AND destination_id = '"
                + destination + "'");
    }

    private String newRun(LocalDate date) throws Exception {
        String response = asAdmin(post(PLANNING + "/runs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"originId\":\"" + origin + "\",\"planningDate\":\"" + date + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.run.id");
    }

    private String newTrip(String runId, LocalDate date) throws Exception {
        String departure = date.atTime(8, 0).atZone(LIMA).toOffsetDateTime().toString();
        String response = asAdmin(post(PLANNING + "/runs/" + runId + "/trips").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleId\":\"" + vehicle() + "\",\"plannedDepartureAt\":\"" + departure
                                + "\",\"version\":0}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.trip.id");
    }

    private static String version(String tripId) {
        return value("SELECT version FROM tms.trip WHERE id = '" + tripId + "'");
    }

    private ResultActions asAdmin(AbstractMockHttpServletRequestBuilder<?> builder) throws Exception {
        return asUser(ADMIN_AUTH, builder);
    }

    private ResultActions asUser(UUID auth, AbstractMockHttpServletRequestBuilder<?> builder) throws Exception {
        builder.header("Authorization", "Bearer " + TestJwts.validFor(auth));
        builder.header(ApiHeaders.COMPANY_ID, COMPANY.toString());
        return mockMvc.perform(builder);
    }

    private static String order(String destinationId, LocalDate serviceDate) {
        int number = SEQUENCE.incrementAndGet();
        String id = insertReturningId("INSERT INTO tms.transport_order (company_id, order_number, origin_id,"
                + " destination_id, service_date, status, total_weight_kg, total_volume_m3, total_pallets,"
                + " customer_name, external_source, external_reference) VALUES ('" + COMPANY + "', 'TO-RDR-"
                + String.format(Locale.ROOT, "%06d", number) + "', '" + origin + "', '" + destinationId + "', '"
                + serviceDate + "', 'READY_FOR_PLANNING', 100, 1, 1, 'Cliente SAC', 'SAPB1_PE', 'PED-RDR-"
                + number + "')");
        execute("INSERT INTO tms.transport_order_line (order_id, line_number, material_code, material_description,"
                + " quantity, uom) VALUES ('" + id + "', 1, 'SKU-100', 'Cemento', 10, 'UN')");
        return id;
    }

    private static String vehicle() {
        int number = SEQUENCE.incrementAndGet();
        String type = insertReturningId("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg,"
                + " max_volume_m3, max_pallets) VALUES ('" + COMPANY + "', 'RDR-TYPE-" + number
                + "', 'Type', 100000, 400, 1000)");
        return insertReturningId("INSERT INTO tms.vehicle (company_id, code, license_plate, carrier_id,"
                + " vehicle_type_id) VALUES ('" + COMPANY + "', 'RDR-VEH-" + number + "', '"
                + String.format(Locale.ROOT, "R%02d-%03d", number % 100, number) + "', '" + carrier + "', '" + type
                + "')");
    }

    /** One statement as the runtime role, scoped to a company and (when given) a carrier and a driver. */
    private static String asRuntimeRole(UUID companyId, String carrierId, String driverId, String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl)) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                scopeTo(statement, companyId, carrierId, driverId);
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

    /** Rows a write touched as the runtime role, rolled back; {@code -1} when RLS refused it outright. */
    private static int rowsWrittenAsRuntimeRole(UUID companyId, String carrierId, String driverId, String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl)) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                scopeTo(statement, companyId, carrierId, driverId);
                return statement.executeUpdate(sql);
            } catch (SQLException refused) {
                if ("42501".equals(refused.getSQLState())) {
                    return -1;
                }
                throw refused;
            } finally {
                connection.rollback();
            }
        } catch (SQLException failed) {
            throw new IllegalStateException("could not run " + sql, failed);
        }
    }

    private static void scopeTo(java.sql.Statement statement, UUID companyId, String carrierId, String driverId)
            throws SQLException {
        statement.execute("SELECT set_config('tms.company_id', '" + companyId + "', true), set_config('tms.carrier_id', '"
                + (carrierId == null ? "" : carrierId) + "', true), set_config('tms.driver_id', '"
                + (driverId == null ? "" : driverId) + "', true)");
        statement.execute("SET LOCAL ROLE tms_app");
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
