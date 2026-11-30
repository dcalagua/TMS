package com.ebim.tms.planning.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.integration.domain.IntegrationSecrets;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.TestJwts;
import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.nio.file.Files;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

/**
 * V82 end to end: the driver-app parity features of the carrier portal - the trip chat, the load check
 * before the first stop and position proposals for a stop's location - with the office's side of each,
 * idempotent replays, and the carrier boundary held both by the services (one 404) and, as the runtime
 * role, by the RESTRICTIVE policies.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DriverAppParityIntegrationTest.JwtDecoderOverride.class)
class DriverAppParityIntegrationTest {

    private static final String PLANNING = "/api/v1/planning";
    private static final String TRIPS = PLANNING + "/trips";
    private static final String PORTAL = "/api/v1/portal/trips";
    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    private static final UUID ORGANIZATION = UUID.fromString("82828282-0000-4000-8000-000000000001");
    private static final UUID COMPANY = UUID.fromString("82828282-0000-4000-8000-0000000000c1");
    private static final UUID ADMIN_AUTH = UUID.fromString("82828282-0000-4000-8000-0000000000e1");
    private static final UUID CARRIER_A_AUTH = UUID.fromString("82828282-0000-4000-8000-0000000000e2");
    private static final UUID CARRIER_B_AUTH = UUID.fromString("82828282-0000-4000-8000-0000000000e3");

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private static String jdbcUrl;
    private static String origin;
    private static String destination;
    private static String carrierA;
    private static String carrierB;
    private static String warehouseToken;

    @Autowired
    private MockMvc mockMvc;

    @TestConfiguration(proxyBeanMethods = false)
    static class JwtDecoderOverride {
        @Bean
        @Primary
        JwtDecoder testJwtDecoder() {
            return TestJwts.decoder();
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws IOException {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_driver_app_parity");
        seed();
        String root = Files.createTempDirectory("tms-driver-app-evidence").toAbsolutePath().toString();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
        registry.add("tms.storage.evidence.mode", () -> "LOCAL");
        registry.add("tms.storage.evidence.root", () -> root);
    }

    private static void seed() {
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%1$s', 'DAP-ORG', 'Driver App Org');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%2$s', '%1$s', 'DAP-A', 'Driver App Company', 'America/Lima');
                INSERT INTO tms.company_settings (company_id, dispatch_confirmation_mode)
                    VALUES ('%2$s', 'EXTERNAL_REQUIRED');
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES
                    ('%3$s', 'dap.admin@example.invalid', 'Office Admin');
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%1$s', '%2$s' FROM tms.app_user WHERE email = 'dap.admin@example.invalid';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = 'dap.admin@example.invalid'
                JOIN tms.role r ON r.code = 'COMPANY_ADMIN';
                """.formatted(ORGANIZATION, COMPANY, ADMIN_AUTH));
        origin = insertReturningId("INSERT INTO tms.location (company_id, code, name, external_system,"
                + " external_reference) VALUES ('" + COMPANY + "', 'CD-LIMA', 'CD Lima', 'EWM', 'CD01')");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + origin + "', 'ORIGIN')");
        destination = insertReturningId("INSERT INTO tms.location (company_id, code, name, latitude, longitude)"
                + " VALUES ('" + COMPANY + "', 'CLIENTE-1', 'Cliente Uno', -12.050000, -77.040000)");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + destination + "', 'DESTINATION')");
        carrierA = insertReturningId("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type,"
                + " tax_id_value) VALUES ('" + COMPANY + "', 'TRSA', 'Transportes SA', 'RUC', '20100000019')");
        carrierB = insertReturningId("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type,"
                + " tax_id_value) VALUES ('" + COMPANY + "', 'TRSB', 'Transportes SB', 'RUC', '20100000027')");
        carrierUser(CARRIER_A_AUTH, "chofer.dap.a@example.invalid", carrierA);
        carrierUser(CARRIER_B_AUTH, "chofer.dap.b@example.invalid", carrierB);
        warehouseToken = client("EWM", "integration.dispatch:write");
    }

    private static void carrierUser(UUID auth, String email, String carrier) {
        execute("""
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES ('%1$s', '%2$s', '%2$s');
                INSERT INTO tms.membership (app_user_id, organization_id, company_id, carrier_id)
                SELECT id, '%3$s', '%4$s', '%5$s' FROM tms.app_user WHERE email = '%2$s';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = '%2$s'
                JOIN tms.role r ON r.code = 'CARRIER_OPERATOR';
                """.formatted(auth, email, ORGANIZATION, COMPANY, carrier));
    }

    // -----------------------------------------------------------------------------------------

    @Test
    @DisplayName("chat: the carrier writes (with a photo), the office is alerted once per burst, reads and replies;"
            + " a replay writes nothing twice; another carrier sees nothing")
    void tripChat() throws Exception {
        Shipment shipment = dispatchedShipment(carrierA);
        String trip = "'" + shipment.tripId + "'";

        String key = UUID.randomUUID().toString();
        message(CARRIER_A_AUTH, shipment.tripId, key, "Llegando en 10 min, tráfico en la Panamericana", true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages.length()").value(1))
                .andExpect(jsonPath("$.messages[0].authorSide").value("CARRIER"))
                .andExpect(jsonPath("$.messages[0].hasPhoto").value(true))
                .andExpect(jsonPath("$.messages[0].mine").value(true));
        // The offline queue resends it: same answer, one row.
        message(CARRIER_A_AUTH, shipment.tripId, key, "Llegando en 10 min, tráfico en la Panamericana", true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages.length()").value(1));
        message(CARRIER_A_AUTH, shipment.tripId, UUID.randomUUID().toString(), "¿Dejo la carga en portería?", false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages.length()").value(2));
        // A message needs a key, and something in it.
        message(CARRIER_A_AUTH, shipment.tripId, null, "sin clave", false).andExpect(status().isBadRequest());
        message(CARRIER_A_AUTH, shipment.tripId, UUID.randomUUID().toString(), " ", false)
                .andExpect(status().isBadRequest());

        assertThat(value("SELECT count(*) FROM tms.trip_message WHERE trip_id = " + trip)).isEqualTo("2");
        // Two messages before anybody read them: one alert.
        assertThat(value("SELECT count(*) FROM tms.notification WHERE entity_id = " + trip
                + " AND type = 'TRIP_MESSAGE_RECEIVED' AND resolved_at IS NULL")).isEqualTo("1");

        asAdmin(get(TRIPS + "/" + shipment.tripId + "/messages")).andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(2))
                .andExpect(jsonPath("$.messages[0].mine").value(false));
        asAdmin(get(PLANNING + "/trip-messages/unread")).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.tripId == '" + shipment.tripId + "')].unreadCount").value(2));
        String firstMessage = JsonPath.read(asAdmin(get(TRIPS + "/" + shipment.tripId + "/messages"))
                .andReturn().getResponse().getContentAsString(), "$.messages[0].id");
        asAdmin(get(TRIPS + "/" + shipment.tripId + "/messages/" + firstMessage + "/photo"))
                .andExpect(status().isOk());

        asAdmin(post(TRIPS + "/" + shipment.tripId + "/messages/read")).andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));
        assertThat(value("SELECT count(*) FROM tms.notification WHERE entity_id = " + trip
                + " AND type = 'TRIP_MESSAGE_RECEIVED' AND resolved_at IS NULL")).isEqualTo("0");

        asAdmin(multipart(TRIPS + "/" + shipment.tripId + "/messages").param("body", "Sí, en portería 2."))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages.length()").value(3))
                .andExpect(jsonPath("$.messages[2].authorSide").value("OFFICE"));
        asCarrier(CARRIER_A_AUTH, get(PORTAL + "/" + shipment.tripId + "/messages")).andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));
        asCarrier(CARRIER_A_AUTH, post(PORTAL + "/" + shipment.tripId + "/messages/read"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.unreadCount").value(0));

        // A new message after the office read the last burst rings again.
        message(CARRIER_A_AUTH, shipment.tripId, UUID.randomUUID().toString(), "Listo, descargado.", false)
                .andExpect(status().isOk());
        assertThat(value("SELECT count(*) FROM tms.notification WHERE entity_id = " + trip
                + " AND type = 'TRIP_MESSAGE_RECEIVED'")).isEqualTo("2");

        // Carrier B: one 404 for reading, writing and the photo; nothing written.
        asCarrier(CARRIER_B_AUTH, get(PORTAL + "/" + shipment.tripId + "/messages")).andExpect(status().isNotFound());
        message(CARRIER_B_AUTH, shipment.tripId, UUID.randomUUID().toString(), "intruso", false)
                .andExpect(status().isNotFound());
        asCarrier(CARRIER_B_AUTH, get(PORTAL + "/" + shipment.tripId + "/messages/" + firstMessage + "/photo"))
                .andExpect(status().isNotFound());
        // The carrier cannot use the office's side, nor the office the portal's.
        asCarrier(CARRIER_A_AUTH, get(TRIPS + "/" + shipment.tripId + "/messages")).andExpect(status().isForbidden());
        asAdmin(multipart(PORTAL + "/" + shipment.tripId + "/messages").param("body", "x")
                .header(ApiHeaders.IDEMPOTENCY_KEY, UUID.randomUUID().toString())).andExpect(status().isForbidden());

        String sql = "SELECT count(*) FROM tms.trip_message WHERE trip_id = " + trip;
        assertThat(asRuntimeRole(carrierB, sql)).isEqualTo("0");
        assertThat(asRuntimeRole(carrierA, sql)).isEqualTo("4");
        assertThat(asRuntimeRole(null, sql)).isEqualTo("4");
        assertThat(rowsWrittenAsRuntimeRole(carrierB, "INSERT INTO tms.trip_message (company_id, trip_id,"
                + " author_app_user_id, author_side, body, sent_at, idempotency_key) SELECT '" + COMPANY + "', " + trip
                + ", id, 'CARRIER', 'cross-carrier', now(), 'k-cross' FROM tms.app_user WHERE email ="
                + " 'chofer.dap.b@example.invalid'")).isEqualTo(-1);
    }

    @Test
    @DisplayName("load check: REQUIRED blocks the portal's first stop until the driver confirms; discrepancies open"
            + " a LOAD_DISCREPANCY incident; the trip lifecycle does not move; another carrier sees nothing")
    void loadCheck() throws Exception {
        asAdmin(put("/api/v1/admin/companies/current/driver-app").contentType(MediaType.APPLICATION_JSON)
                .content("{\"loadCheckMode\":\"REQUIRED\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.loadCheckMode").value("REQUIRED"));
        try {
            Shipment shipment = dispatchedShipment(carrierA);
            String trip = "'" + shipment.tripId + "'";
            String stopId = stopIdOf(shipment);
            String lineId = value("SELECT id FROM tms.transport_order_line WHERE order_id = '" + shipment.orderId + "'");

            asCarrier(CARRIER_A_AUTH, get(PORTAL + "/" + shipment.tripId + "/load-check")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.mode").value("REQUIRED"))
                    .andExpect(jsonPath("$.check").doesNotExist());
            // The gate: no stop action before the check - the office stays free.
            stopAction(CARRIER_A_AUTH, shipment.tripId, stopId, "arrive").andExpect(status().isConflict());

            // Carrier B cannot check carrier A's load.
            loadCheck(CARRIER_B_AUTH, shipment.tripId, UUID.randomUUID().toString(), "[]")
                    .andExpect(status().isNotFound());
            // A discrepancy must name an order of this trip and a reason.
            loadCheck(CARRIER_A_AUTH, shipment.tripId, UUID.randomUUID().toString(),
                    "[{\"orderId\":\"" + UUID.randomUUID() + "\",\"kind\":\"MISSING\",\"reason\":\"x\"}]")
                    .andExpect(status().isBadRequest());
            loadCheck(CARRIER_A_AUTH, shipment.tripId, UUID.randomUUID().toString(),
                    "[{\"orderId\":\"" + shipment.orderId + "\",\"kind\":\"MISSING\",\"reason\":\" \"}]")
                    .andExpect(status().isBadRequest());

            String key = UUID.randomUUID().toString();
            String discrepancies = "[{\"orderId\":\"" + shipment.orderId + "\",\"orderLineId\":\"" + lineId
                    + "\",\"kind\":\"MISSING\",\"quantity\":5,\"reason\":\"Faltan 5 bolsas\"}]";
            loadCheck(CARRIER_A_AUTH, shipment.tripId, key, discrepancies).andExpect(status().isOk())
                    .andExpect(jsonPath("$.check.outcome").value("WITH_DISCREPANCIES"))
                    .andExpect(jsonPath("$.check.hasPhoto").value(true))
                    .andExpect(jsonPath("$.check.discrepancies[0].kind").value("MISSING"))
                    .andExpect(jsonPath("$.check.discrepancies[0].materialCode").value("SKU-100"))
                    .andExpect(jsonPath("$.check.tripExceptionId").isNotEmpty());
            // Replayed from the offline queue: the same answer, nothing twice.
            loadCheck(CARRIER_A_AUTH, shipment.tripId, key, discrepancies).andExpect(status().isOk());
            assertThat(value("SELECT count(*) FROM tms.trip_load_check WHERE trip_id = " + trip)).isEqualTo("1");
            assertThat(value("SELECT count(*) FROM tms.trip_exception WHERE trip_id = " + trip
                    + " AND exception_type = 'LOAD_DISCREPANCY' AND status = 'OPEN'")).isEqualTo("1");
            assertThat(value("SELECT count(*) FROM tms.notification WHERE entity_id = " + trip
                    + " AND type = 'EXCEPTION_OPENED'")).isEqualTo("1");
            // One check per trip.
            loadCheck(CARRIER_A_AUTH, shipment.tripId, UUID.randomUUID().toString(), "[]")
                    .andExpect(status().isConflict());

            // A check, not a dispatch: the trip is where it was, and the stop now opens.
            assertThat(value("SELECT status FROM tms.trip WHERE id = " + trip)).isEqualTo("IN_TRANSIT");
            stopAction(CARRIER_A_AUTH, shipment.tripId, stopId, "arrive").andExpect(status().isOk());

            asAdmin(get(TRIPS + "/" + shipment.tripId + "/load-check")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.check.discrepancies.length()").value(1))
                    .andExpect(jsonPath("$.check.checkedByName").isNotEmpty());
            asAdmin(get(TRIPS + "/" + shipment.tripId + "/load-check/photo")).andExpect(status().isOk());
            asCarrier(CARRIER_B_AUTH, get(PORTAL + "/" + shipment.tripId + "/load-check"))
                    .andExpect(status().isNotFound());

            for (String sql : List.of("SELECT count(*) FROM tms.trip_load_check WHERE trip_id = " + trip,
                    "SELECT count(*) FROM tms.trip_load_check_line l WHERE l.order_id = '" + shipment.orderId + "'")) {
                assertThat(asRuntimeRole(carrierB, sql)).as(sql).isEqualTo("0");
                assertThat(asRuntimeRole(carrierA, sql)).as(sql).isEqualTo("1");
                assertThat(asRuntimeRole(null, sql)).as(sql).isEqualTo("1");
            }
        } finally {
            asAdmin(put("/api/v1/admin/companies/current/driver-app").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"loadCheckMode\":\"OPTIONAL\"}")).andExpect(status().isOk());
        }
    }

    @Test
    @DisplayName("OPTIONAL: stops open without a check, and a clean check confirms without an incident")
    void optionalLoadCheck() throws Exception {
        Shipment shipment = dispatchedShipment(carrierA);
        String stopId = stopIdOf(shipment);
        stopAction(CARRIER_A_AUTH, shipment.tripId, stopId, "arrive").andExpect(status().isOk());
        loadCheck(CARRIER_A_AUTH, shipment.tripId, UUID.randomUUID().toString(), "[]").andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("OPTIONAL"))
                .andExpect(jsonPath("$.check.outcome").value("CONFIRMED"))
                .andExpect(jsonPath("$.check.tripExceptionId").doesNotExist());
        assertThat(value("SELECT count(*) FROM tms.trip_exception WHERE trip_id = '" + shipment.tripId + "'"))
                .isEqualTo("0");
    }

    @Test
    @DisplayName("location proposal: the driver proposes from the stop, nothing moves until the office approves;"
            + " a reject leaves the location; another carrier can neither propose nor read")
    void locationProposal() throws Exception {
        Shipment shipment = dispatchedShipment(carrierA);
        String stopId = stopIdOf(shipment);
        String key = UUID.randomUUID().toString();
        String body = "{\"latitude\":-12.0461,\"longitude\":-77.0428,\"accuracyM\":12.5,"
                + "\"note\":\"La entrada es por la calle lateral\"}";

        String proposal = JsonPath.read(propose(CARRIER_A_AUTH, shipment.tripId, stopId, key, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.previousLatitude").value(-12.05))
                .andExpect(jsonPath("$.distanceFromCurrentM").isNumber())
                .andReturn().getResponse().getContentAsString(), "$.id");
        propose(CARRIER_A_AUTH, shipment.tripId, stopId, key, body).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(proposal));
        assertThat(value("SELECT count(*) FROM tms.location_position_proposal WHERE trip_id = '" + shipment.tripId
                + "'")).isEqualTo("1");
        // Nothing moved yet.
        assertThat(value("SELECT latitude FROM tms.location WHERE id = '" + destination + "'")).isEqualTo("-12.050000");

        propose(CARRIER_B_AUTH, shipment.tripId, stopId, UUID.randomUUID().toString(), body)
                .andExpect(status().isNotFound());
        propose(CARRIER_A_AUTH, shipment.tripId, stopId, UUID.randomUUID().toString(), "{\"latitude\":-12.04}")
                .andExpect(status().isBadRequest());
        asCarrier(CARRIER_A_AUTH, get(PORTAL + "/" + shipment.tripId + "/location-proposals"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        asCarrier(CARRIER_B_AUTH, get(PORTAL + "/" + shipment.tripId + "/location-proposals"))
                .andExpect(status().isNotFound());
        // The office review is not the carrier's.
        asCarrier(CARRIER_A_AUTH, post("/api/v1/masterdata/location-proposals/" + proposal + "/approve"))
                .andExpect(status().isForbidden());

        asAdmin(get("/api/v1/masterdata/location-proposals").param("status", "PENDING")).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + proposal + "')].locationCode").value("CLIENTE-1"));
        asAdmin(post("/api/v1/masterdata/location-proposals/" + proposal + "/approve")
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Verificado con el cliente\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.reviewedByName").value("Office Admin"));
        assertThat(value("SELECT latitude || ',' || longitude FROM tms.location WHERE id = '" + destination + "'"))
                .isEqualTo("-12.046100,-77.042800");
        assertThat(value("SELECT count(*) FROM tms.audit_event WHERE aggregate_id = '" + destination
                + "' AND action = 'UPDATE'")).isEqualTo("1");
        asAdmin(post("/api/v1/masterdata/location-proposals/" + proposal + "/reject"))
                .andExpect(status().isConflict());

        String second = JsonPath.read(propose(CARRIER_A_AUTH, shipment.tripId, stopId, UUID.randomUUID().toString(),
                "{\"latitude\":-12.1,\"longitude\":-77.1}").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.id");
        asAdmin(post("/api/v1/masterdata/location-proposals/" + second + "/reject")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        assertThat(value("SELECT latitude FROM tms.location WHERE id = '" + destination + "'")).isEqualTo("-12.046100");

        String sql = "SELECT count(*) FROM tms.location_position_proposal WHERE trip_id = '" + shipment.tripId + "'";
        assertThat(asRuntimeRole(carrierB, sql)).isEqualTo("0");
        assertThat(asRuntimeRole(carrierA, sql)).isEqualTo("2");
        assertThat(asRuntimeRole(null, sql)).isEqualTo("2");
    }

    // -----------------------------------------------------------------------------------------

    private record Shipment(String tripId, String orderId, String shipmentNumber, String orderReference,
            String plate) {
    }

    private ResultActions message(UUID auth, String tripId, String key, String body, boolean withPhoto)
            throws Exception {
        MockMultipartHttpServletRequestBuilder request = multipart(PORTAL + "/" + tripId + "/messages");
        request.param("body", body);
        if (withPhoto) {
            request.file(new MockMultipartFile("photo", "foto.jpg", "image/jpeg", "photo-bytes".getBytes()));
        }
        if (key != null) {
            request.header(ApiHeaders.IDEMPOTENCY_KEY, key);
        }
        return asCarrier(auth, request);
    }

    private ResultActions loadCheck(UUID auth, String tripId, String key, String discrepancies) throws Exception {
        MockMultipartHttpServletRequestBuilder request = multipart(PORTAL + "/" + tripId + "/load-check");
        request.param("discrepancies", discrepancies);
        request.param("notes", "Revisado en muelle 3");
        request.file(new MockMultipartFile("photo", "camion.jpg", "image/jpeg", "truck-bytes".getBytes()));
        request.header(ApiHeaders.IDEMPOTENCY_KEY, key);
        return asCarrier(auth, request);
    }

    private ResultActions propose(UUID auth, String tripId, String stopId, String key, String body) throws Exception {
        return asCarrier(auth, post(PORTAL + "/" + tripId + "/stops/" + stopId + "/location-proposal")
                .header(ApiHeaders.IDEMPOTENCY_KEY, key)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions stopAction(UUID auth, String tripId, String stopId, String action) throws Exception {
        return asCarrier(auth, post(PORTAL + "/" + tripId + "/stops/" + stopId + "/" + action)
                .header(ApiHeaders.IDEMPOTENCY_KEY, UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content("{}"));
    }

    private String stopIdOf(Shipment shipment) throws Exception {
        String detail = asCarrier(CARRIER_A_AUTH, get(PORTAL + "/" + shipment.tripId)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(detail, "$.stops[0].stopId");
    }

    private Shipment dispatchedShipment(String carrier) throws Exception {
        LocalDate date = LocalDate.now(LIMA).minusDays(30).plusDays(SEQUENCE.incrementAndGet() % 25);
        String order = order(date);
        String run = newRun(date);
        String trip = newTrip(run, date, carrier);
        asAdmin(post(TRIPS + "/" + trip + "/assignments").contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"" + order + "\"}")).andExpect(status().isOk());
        asAdmin(post(PLANNING + "/runs/" + run + "/confirm").contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}")).andExpect(status().isOk());
        Shipment shipment = new Shipment(trip, order,
                value("SELECT shipment_number FROM tms.trip WHERE id = '" + trip + "'"),
                value("SELECT external_reference FROM tms.transport_order WHERE id = '" + order + "'"),
                value("SELECT v.license_plate FROM tms.trip t JOIN tms.vehicle v ON v.id = t.vehicle_id WHERE t.id = '"
                        + trip + "'"));
        String reference = "SLS-DAP-" + SEQUENCE.incrementAndGet();
        String body = """
                {"sourceSystem":"EWM_EBIM","dispatchReference":"%s","revision":1,"transportReference":"%s",
                 "loadReference":"CRG-%s","warehouseCode":"CD01","actualDispatchAt":"%s",
                 "carrier":{"code":"TRSA","name":"Transportes SA"},"vehicle":{"licensePlate":"%s","type":"FURGON"},
                 "totals":{"handlingUnits":2,"weightKg":1000},
                 "orders":[{"externalSource":"SAPB1_PE","externalReference":"%s","warehouseOrderNumber":"ORR-1",
                   "status":"SHIPPED","handlingUnits":2,"weightKg":1000,
                   "lines":[{"lineNumber":1,"materialCode":"SKU-100","quantity":100,"uom":"UN","handlingUnitCode":"HU-1"}]}],
                 "document":{"format":"SLS","version":"LOGFIRE-1","contentType":"text/plain","content":"[H1]|CD01"}}
                """.formatted(reference, shipment.shipmentNumber, reference, OffsetDateTime.now(),
                shipment.plate, shipment.orderReference);
        mockMvc.perform(post("/integration/v1/dispatch-confirmations")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + warehouseToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        assertThat(value("SELECT status FROM tms.trip WHERE id = '" + trip + "'")).isEqualTo("IN_TRANSIT");
        return shipment;
    }

    private String newRun(LocalDate date) throws Exception {
        String response = asAdmin(post(PLANNING + "/runs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"originId\":\"" + origin + "\",\"planningDate\":\"" + date + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.run.id");
    }

    private String newTrip(String runId, LocalDate date, String carrier) throws Exception {
        String departure = date.atTime(8, 0).atZone(LIMA).toOffsetDateTime().toString();
        String response = asAdmin(post(PLANNING + "/runs/" + runId + "/trips").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleId\":\"" + vehicle(carrier) + "\",\"plannedDepartureAt\":\"" + departure
                                + "\",\"version\":0}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.trip.id");
    }

    private ResultActions asAdmin(AbstractMockHttpServletRequestBuilder<?> builder) throws Exception {
        return asCarrier(ADMIN_AUTH, builder);
    }

    private ResultActions asCarrier(UUID auth, AbstractMockHttpServletRequestBuilder<?> builder) throws Exception {
        builder.header("Authorization", "Bearer " + TestJwts.validFor(auth));
        builder.header(ApiHeaders.COMPANY_ID, COMPANY.toString());
        return mockMvc.perform(builder);
    }

    private static String order(LocalDate serviceDate) {
        int number = SEQUENCE.incrementAndGet();
        String id = insertReturningId("INSERT INTO tms.transport_order (company_id, order_number, origin_id,"
                + " destination_id, service_date, status, total_weight_kg, total_volume_m3, total_pallets,"
                + " customer_name, external_source, external_reference) VALUES ('" + COMPANY + "', 'TO-DAP-"
                + String.format(Locale.ROOT, "%06d", number) + "', '" + origin + "', '" + destination + "', '"
                + serviceDate + "', 'READY_FOR_PLANNING', 1000, 10, 10, 'Cliente Uno SAC', 'SAPB1_PE', 'PED-DAP-"
                + number + "')");
        execute("INSERT INTO tms.transport_order_line (order_id, line_number, material_code, material_description,"
                + " quantity, uom) VALUES ('" + id + "', 1, 'SKU-100', 'Cemento', 100, 'UN')");
        return id;
    }

    private static String vehicle(String carrier) {
        int number = SEQUENCE.incrementAndGet();
        String type = insertReturningId("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg,"
                + " max_volume_m3, max_pallets) VALUES ('" + COMPANY + "', 'DAP-TYPE-" + number
                + "', 'Type', 100000, 400, 1000)");
        return insertReturningId("INSERT INTO tms.vehicle (company_id, code, license_plate, carrier_id,"
                + " vehicle_type_id) VALUES ('" + COMPANY + "', 'DAP-VEH-" + number + "', '"
                + String.format(Locale.ROOT, "D%02d-%03d", number % 100, number) + "', '" + carrier + "', '" + type
                + "')");
    }

    private static String client(String name, String scope) {
        String clientId = IntegrationSecrets.newClientId();
        String secret = IntegrationSecrets.newSecret();
        String rowId = insertReturningId("INSERT INTO tms.integration_client (company_id, client_id, name,"
                + " secret_hash) VALUES ('" + COMPANY + "', '" + clientId + "', '" + name + "', '"
                + IntegrationSecrets.hash(secret) + "')");
        execute("INSERT INTO tms.integration_client_scope (integration_client_id, scope) VALUES ('" + rowId + "', '"
                + scope + "')");
        return IntegrationSecrets.toBearerToken(clientId, secret);
    }

    private static String asRuntimeRole(String carrier, String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl)) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                scopeTo(statement, carrier);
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

    private static int rowsWrittenAsRuntimeRole(String carrier, String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl)) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                scopeTo(statement, carrier);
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

    private static void scopeTo(java.sql.Statement statement, String carrier) throws SQLException {
        statement.execute("SELECT set_config('tms.company_id', '" + COMPANY + "', true), set_config("
                + "'tms.carrier_id', '" + (carrier == null ? "" : carrier) + "', true)");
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
