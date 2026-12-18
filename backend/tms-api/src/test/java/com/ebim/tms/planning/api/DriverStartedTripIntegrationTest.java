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
import com.ebim.tms.notification.application.DriverPushDispatchService;
import com.ebim.tms.notification.application.port.PushNotificationPort;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.TestJwts;
import com.jayway.jsonpath.JsonPath;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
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
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

/**
 * ADR-044 end to end, in a company with no warehouse integration ({@code MANUAL}): a confirmed trip is
 * visible to its carrier as «Próximo»; a driver login sees only the trips assigned to its fleet driver -
 * in the services and in Row Level Security - while the carrier's operator sees all of them; the driver
 * starts the trip with the same transitions and side effects as an office dispatch, as source DRIVER;
 * the company's rules refuse the start with specific answers; pushes ring only the people who can see
 * the trip; and a driver reads no invoices.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DriverStartedTripIntegrationTest.Overrides.class)
class DriverStartedTripIntegrationTest {

    private static final String PLANNING = "/api/v1/planning";
    private static final String TRIPS = PLANNING + "/trips";
    private static final String PORTAL = "/api/v1/portal/trips";
    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    private static final UUID ORGANIZATION = UUID.fromString("96969696-0000-4000-8000-000000000001");
    private static final UUID COMPANY = UUID.fromString("96969696-0000-4000-8000-0000000000c1");
    private static final UUID ADMIN_AUTH = UUID.fromString("96969696-0000-4000-8000-0000000000e1");
    private static final UUID OPERATOR_AUTH = UUID.fromString("96969696-0000-4000-8000-0000000000e2");
    private static final UUID DRIVER_ONE_AUTH = UUID.fromString("96969696-0000-4000-8000-0000000000e3");
    private static final UUID DRIVER_TWO_AUTH = UUID.fromString("96969696-0000-4000-8000-0000000000e4");

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private static String jdbcUrl;
    private static String origin;
    private static String destination;
    private static String carrier;
    private static String driverOne;
    private static String driverTwo;
    private static String driverThree;
    private static String warehouseToken;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DriverPushDispatchService pushDispatcher;

    @Autowired
    private PushStub push;

    /** Records every send. */
    static class PushStub implements PushNotificationPort {

        final List<String> tokens = new CopyOnWriteArrayList<>();

        @Override
        public String provider() {
            return "STUB";
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public PushResult send(String registrationToken, PushMessage message) {
            tokens.add(registrationToken);
            return PushResult.sent("projects/x/messages/" + tokens.size());
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Overrides {
        @Bean
        @Primary
        JwtDecoder testJwtDecoder() {
            return TestJwts.decoder();
        }

        @Bean
        @Primary
        PushStub pushStub() {
            return new PushStub();
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_driver_started_trip");
        seed();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    private static void seed() {
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%1$s', 'DRV-ORG', 'Driver Org');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%2$s', '%1$s', 'DRV-A', 'Driver Company', 'America/Lima');
                INSERT INTO tms.company_settings (company_id, dispatch_confirmation_mode) VALUES ('%2$s', 'MANUAL');
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES
                    ('%3$s', 'drv.admin@example.invalid', 'Office Admin');
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%1$s', '%2$s' FROM tms.app_user WHERE email = 'drv.admin@example.invalid';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = 'drv.admin@example.invalid'
                JOIN tms.role r ON r.code = 'COMPANY_ADMIN';
                """.formatted(ORGANIZATION, COMPANY, ADMIN_AUTH));
        origin = insertReturningId("INSERT INTO tms.location (company_id, code, name, external_system,"
                + " external_reference) VALUES ('" + COMPANY + "', 'CD-LIMA', 'CD Lima', 'EWM', 'CD01')");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + origin + "', 'ORIGIN')");
        destination = insertReturningId("INSERT INTO tms.location (company_id, code, name) VALUES ('" + COMPANY
                + "', 'CLIENTE-1', 'Cliente Uno')");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + destination + "', 'DESTINATION')");
        carrier = insertReturningId("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type,"
                + " tax_id_value) VALUES ('" + COMPANY + "', 'TRSA', 'Transportes SA', 'RUC', '20100000019')");
        driverOne = driver("CH-01", "Pedro", "40404041");
        driverTwo = driver("CH-02", "Juan", "40404042");
        driverThree = driver("CH-03", "Luis", "40404043");
        carrierLogin(OPERATOR_AUTH, "operador.drv@example.invalid", null, "CARRIER_OPERATOR");
        carrierLogin(DRIVER_ONE_AUTH, "chofer.uno@example.invalid", driverOne, "CARRIER_DRIVER");
        carrierLogin(DRIVER_TWO_AUTH, "chofer.dos@example.invalid", driverTwo, "CARRIER_DRIVER");
        warehouseToken = client("EWM", "integration.dispatch:write");
    }

    private static String driver(String code, String name, String document) {
        return insertReturningId("INSERT INTO tms.driver (company_id, code, first_name, last_name, document_type,"
                + " document_number, license_number, carrier_id) VALUES ('" + COMPANY + "', '" + code + "', '" + name
                + "', 'Ramírez', 'DNI', '" + document + "', 'Q" + document + "', '" + carrier + "')");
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
    @DisplayName("MANUAL: a confirmed trip is «Próximo» for its driver and the operator; another driver gets 404")
    void upcomingTripsAndDriverIsolation() throws Exception {
        Shipment mine = confirmedShipment(driverOne);
        Shipment theirs = confirmedShipment(driverTwo);

        String list = asUser(DRIVER_ONE_AUTH, get(PORTAL + "?days=30")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> ids = JsonPath.read(list, "$[*].tripId");
        assertThat(ids).contains(mine.tripId).doesNotContain(theirs.tripId);
        assertThat((List<String>) JsonPath.read(list, "$[?(@.tripId == '" + mine.tripId + "')].phase"))
                .containsExactly("UPCOMING");
        assertThat((List<Object>) JsonPath.read(list, "$[?(@.tripId == '" + mine.tripId + "')].dispatchedAt"))
                .containsExactly((Object) null);

        asUser(DRIVER_ONE_AUTH, get(PORTAL + "/" + mine.tripId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.trip.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.trip.phase").value("UPCOMING"))
                .andExpect(jsonPath("$.start.allowed").value(true))
                .andExpect(jsonPath("$.start.blockers.length()").value(0))
                .andExpect(jsonPath("$.start.dispatchMode").value("MANUAL"))
                .andExpect(jsonPath("$.stops.length()").value(1));
        // Another driver's trip: the same 404 as a trip that does not exist - for every portal door.
        asUser(DRIVER_ONE_AUTH, get(PORTAL + "/" + theirs.tripId)).andExpect(status().isNotFound());
        asUser(DRIVER_ONE_AUTH, get(PORTAL + "/" + theirs.tripId + "/messages")).andExpect(status().isNotFound());
        asUser(DRIVER_ONE_AUTH, get(PORTAL + "/" + theirs.tripId + "/load-check")).andExpect(status().isNotFound());
        start(DRIVER_ONE_AUTH, theirs.tripId, UUID.randomUUID().toString(), "{}").andExpect(status().isNotFound());

        // The carrier's operator sees both.
        String operatorList = asUser(OPERATOR_AUTH, get(PORTAL + "?days=30")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(operatorList, "$[*].tripId")).contains(mine.tripId, theirs.tripId);
        asUser(OPERATOR_AUTH, get(PORTAL + "/" + theirs.tripId)).andExpect(status().isOk());

        // /me names the driver.
        asUser(DRIVER_ONE_AUTH, get("/api/v1/me")).andExpect(status().isOk())
                .andExpect(jsonPath("$.companies[0].driverId").value(driverOne))
                .andExpect(jsonPath("$.companies[0].driverName").value("Ramírez, Pedro"));
    }

    @Test
    @DisplayName("the driver starts the trip: IN_TRANSIT, source DRIVER, the office dispatch's own facts; a replay"
            + " and a second start record nothing")
    void driverStartsTrip() throws Exception {
        Shipment driven = confirmedShipment(driverOne);
        Shipment office = confirmedShipment(driverThree);

        String key = UUID.randomUUID().toString();
        start(DRIVER_ONE_AUTH, driven.tripId, key, "{\"odometerKm\": 120345.67, \"latitude\": -12.05,"
                + " \"longitude\": -77.04}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trip.status").value("IN_TRANSIT"))
                .andExpect(jsonPath("$.trip.phase").value("ON_ROAD"))
                .andExpect(jsonPath("$.trip.dispatchedAt").isNotEmpty())
                .andExpect(jsonPath("$.start").doesNotExist());
        assertThat(value("SELECT dispatch_source FROM tms.trip WHERE id = '" + driven.tripId + "'")).isEqualTo("DRIVER");
        assertThat(value("SELECT u.email FROM tms.trip t JOIN tms.app_user u ON u.id = t.dispatched_by WHERE t.id = '"
                + driven.tripId + "'")).isEqualTo("chofer.uno@example.invalid");
        assertThat(value("SELECT start_odometer_km FROM tms.trip WHERE id = '" + driven.tripId + "'"))
                .isEqualTo("120345.7");
        assertThat(value("SELECT status FROM tms.transport_order WHERE id = '" + driven.orderId + "'"))
                .isEqualTo("IN_EXECUTION");
        assertThat(value("SELECT source FROM tms.transport_event WHERE trip_id = '" + driven.tripId
                + "' AND event_type = 'TRIP_DISPATCHED'")).isEqualTo("CARRIER_PORTAL");

        // The office's dispatch of a twin trip produces the same facts, kind for kind.
        dispatchFromOffice(office);
        assertThat(factsOf(driven.tripId)).isEqualTo(factsOf(office.tripId));
        assertThat(eventTypes("shipment_outbox_event", driven.tripId))
                .contains("SHIPMENT_CONFIRMED", "SHIPMENT_READY", "SHIPMENT_DISPATCHED");

        // The offline queue resends it; then the phone queues a second start with a new key.
        start(DRIVER_ONE_AUTH, driven.tripId, key, "{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.trip.status").value("IN_TRANSIT"));
        start(DRIVER_ONE_AUTH, driven.tripId, UUID.randomUUID().toString(), "{}").andExpect(status().isOk());
        assertThat(value("SELECT count(*) FROM tms.shipment_outbox_event WHERE trip_id = '" + driven.tripId
                + "' AND event_type = 'SHIPMENT_DISPATCHED'")).isEqualTo("1");
        // The same key on a stop action is a client bug.
        String stopId = JsonPath.read(asUser(DRIVER_ONE_AUTH, get(PORTAL + "/" + driven.tripId))
                .andReturn().getResponse().getContentAsString(), "$.stops[0].stopId");
        asUser(DRIVER_ONE_AUTH, post(PORTAL + "/" + driven.tripId + "/stops/" + stopId + "/arrive")
                .header(ApiHeaders.IDEMPOTENCY_KEY, key).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("idempotency-key-reused"));
        // ...and with its own key the driver works the stop: the trip is on the road.
        asUser(DRIVER_ONE_AUTH, post(PORTAL + "/" + driven.tripId + "/stops/" + stopId + "/arrive")
                .header(ApiHeaders.IDEMPOTENCY_KEY, UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stops[0].executionStatus").value("ARRIVED"));
        // A start without a key is refused.
        start(DRIVER_ONE_AUTH, driven.tripId, null, "{}").andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("HYBRID: the driver's start is the first dispatch; the warehouse's confirmation then reconciles")
    void hybridFirstDispatchWins() throws Exception {
        execute("UPDATE tms.company_settings SET dispatch_confirmation_mode = 'HYBRID' WHERE company_id = '"
                + COMPANY + "'");
        try {
            Shipment shipment = confirmedShipment(driverOne);
            start(DRIVER_ONE_AUTH, shipment.tripId, UUID.randomUUID().toString(), "{}").andExpect(status().isOk());
            String departure = value("SELECT actual_departure_at FROM tms.trip WHERE id = '" + shipment.tripId + "'");
            warehouseDispatch(shipment);
            assertThat(value("SELECT dispatch_source FROM tms.trip WHERE id = '" + shipment.tripId + "'"))
                    .isEqualTo("DRIVER");
            assertThat(value("SELECT actual_departure_at FROM tms.trip WHERE id = '" + shipment.tripId + "'"))
                    .isEqualTo(departure);
            assertThat(value("SELECT count(*) FROM tms.shipment_outbox_event WHERE trip_id = '" + shipment.tripId
                    + "' AND event_type = 'SHIPMENT_DISPATCHED'")).isEqualTo("1");
            assertThat(value("SELECT count(*) FROM tms.external_dispatch WHERE trip_id = '" + shipment.tripId + "'"))
                    .isEqualTo("1");
        } finally {
            execute("UPDATE tms.company_settings SET dispatch_confirmation_mode = 'MANUAL' WHERE company_id = '"
                    + COMPANY + "'");
        }
    }

    @Test
    @DisplayName("EXTERNAL_REQUIRED and the company switch refuse the start with their own codes")
    void startRefusals() throws Exception {
        Shipment shipment = confirmedShipment(driverOne);

        execute("UPDATE tms.company_settings SET dispatch_confirmation_mode = 'EXTERNAL_REQUIRED' WHERE company_id = '"
                + COMPANY + "'");
        try {
            asUser(DRIVER_ONE_AUTH, get(PORTAL + "/" + shipment.tripId)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.start.allowed").value(false))
                    .andExpect(jsonPath("$.start.blockers[0]").value("EXTERNAL_CONFIRMATION_REQUIRED"));
            start(DRIVER_ONE_AUTH, shipment.tripId, UUID.randomUUID().toString(), "{}")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("dispatch-requires-external-confirmation"));
        } finally {
            execute("UPDATE tms.company_settings SET dispatch_confirmation_mode = 'MANUAL' WHERE company_id = '"
                    + COMPANY + "'");
        }

        // The administrator switches drivers' starts off through the settings screen.
        asUser(ADMIN_AUTH, put("/api/v1/admin/companies/current/driver-app").contentType(MediaType.APPLICATION_JSON)
                .content("{\"loadCheckMode\":\"OPTIONAL\",\"driverCanStartTrip\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.driverCanStartTrip").value(false));
        try {
            asUser(DRIVER_ONE_AUTH, get(PORTAL + "/" + shipment.tripId)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.start.blockers[0]").value("DRIVER_START_DISABLED"));
            start(DRIVER_ONE_AUTH, shipment.tripId, UUID.randomUUID().toString(), "{}")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("driver-start-disabled"));
        } finally {
            asUser(ADMIN_AUTH, put("/api/v1/admin/companies/current/driver-app").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"loadCheckMode\":\"OPTIONAL\",\"driverCanStartTrip\":true}"))
                    .andExpect(status().isOk());
        }
        assertThat(value("SELECT status FROM tms.trip WHERE id = '" + shipment.tripId + "'")).isEqualTo("CONFIRMED");
        // A client that predates the switch keeps it as it is.
        asUser(ADMIN_AUTH, put("/api/v1/admin/companies/current/driver-app").contentType(MediaType.APPLICATION_JSON)
                .content("{\"loadCheckMode\":\"OPTIONAL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.driverCanStartTrip").value(true));
    }

    @Test
    @DisplayName("a REQUIRED load check blocks the start until the driver confirms the load at the dock")
    void requiredLoadCheckBlocksTheStart() throws Exception {
        Shipment shipment = confirmedShipment(driverOne);
        execute("UPDATE tms.company_settings SET load_check_mode = 'REQUIRED' WHERE company_id = '" + COMPANY + "'");
        try {
            asUser(DRIVER_ONE_AUTH, get(PORTAL + "/" + shipment.tripId)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.start.allowed").value(false))
                    .andExpect(jsonPath("$.start.blockers[0]").value("LOAD_CHECK_REQUIRED"))
                    .andExpect(jsonPath("$.start.loadCheckMode").value("REQUIRED"));
            start(DRIVER_ONE_AUTH, shipment.tripId, UUID.randomUUID().toString(), "{}")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("conflict"));

            asUser(DRIVER_ONE_AUTH, multipart(PORTAL + "/" + shipment.tripId + "/load-check")
                    .param("notes", "Todo conforme").header(ApiHeaders.IDEMPOTENCY_KEY, UUID.randomUUID().toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.check.outcome").value("CONFIRMED"));
            asUser(DRIVER_ONE_AUTH, get(PORTAL + "/" + shipment.tripId)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.start.allowed").value(true));
            start(DRIVER_ONE_AUTH, shipment.tripId, UUID.randomUUID().toString(), "{}").andExpect(status().isOk())
                    .andExpect(jsonPath("$.trip.status").value("IN_TRANSIT"));
        } finally {
            execute("UPDATE tms.company_settings SET load_check_mode = 'OPTIONAL' WHERE company_id = '" + COMPANY
                    + "'");
        }
    }

    @Test
    @DisplayName("RLS: a driver transaction reads and writes only its driver's trips and their children")
    void rowLevelSecurityIsDriverScoped() throws Exception {
        Shipment mine = confirmedShipment(driverOne);
        Shipment theirs = confirmedShipment(driverTwo);
        String both = "('" + mine.tripId + "', '" + theirs.tripId + "')";

        assertThat(asRuntimeRole(carrier, driverOne, "SELECT count(*) FROM tms.trip WHERE id IN " + both))
                .isEqualTo("1");
        assertThat(asRuntimeRole(carrier, driverOne, "SELECT count(*) FROM tms.trip_stop WHERE trip_id IN " + both))
                .isEqualTo("1");
        assertThat(asRuntimeRole(carrier, driverOne, "SELECT count(*) FROM tms.transport_order WHERE id IN ('"
                + mine.orderId + "', '" + theirs.orderId + "')")).isEqualTo("1");
        // The operator (no driver) and the office are not narrowed by the driver.
        assertThat(asRuntimeRole(carrier, null, "SELECT count(*) FROM tms.trip WHERE id IN " + both)).isEqualTo("2");
        assertThat(asRuntimeRole(null, null, "SELECT count(*) FROM tms.trip WHERE id IN " + both)).isEqualTo("2");
        // A write against the other driver's trip touches nothing, or is refused outright.
        assertThat(rowsWrittenAsRuntimeRole(carrier, driverOne, "UPDATE tms.trip SET planned_departure_at = planned_departure_at WHERE id = '"
                + theirs.tripId + "'")).isZero();
        assertThat(rowsWrittenAsRuntimeRole(carrier, driverOne, "INSERT INTO tms.trip_exception (company_id, trip_id,"
                + " exception_type, status, reported_at, reported_by, notes) SELECT '" + COMPANY + "', '"
                + theirs.tripId + "', 'OTHER', 'OPEN', now(), id, 'cross-driver' FROM tms.app_user WHERE email ="
                + " 'chofer.uno@example.invalid'")).isEqualTo(-1);
    }

    @Test
    @DisplayName("push: «Nuevo viaje» on confirmation rings the operator and the assigned driver, not another driver")
    void pushRingsOnlyWhoCanSeeTheTrip() throws Exception {
        String operatorToken = "op-" + UUID.randomUUID();
        String oneToken = "one-" + UUID.randomUUID();
        String twoToken = "two-" + UUID.randomUUID();
        register(OPERATOR_AUTH, operatorToken);
        register(DRIVER_ONE_AUTH, oneToken);
        register(DRIVER_TWO_AUTH, twoToken);
        pushDispatcher.dispatchDue();
        push.tokens.clear();

        Shipment shipment = confirmedShipment(driverOne);
        assertThat(value("SELECT count(*) FROM tms.driver_push WHERE trip_id = '" + shipment.tripId
                + "' AND event_type = 'TRIP_DISPATCHED'")).isEqualTo("1");
        pushDispatcher.dispatchDue();
        assertThat(push.tokens).contains(operatorToken, oneToken).doesNotContain(twoToken);

        // The driver's own start does not ring «Nuevo viaje» again.
        push.tokens.clear();
        start(DRIVER_ONE_AUTH, shipment.tripId, UUID.randomUUID().toString(), "{}").andExpect(status().isOk());
        assertThat(value("SELECT count(*) FROM tms.driver_push WHERE trip_id = '" + shipment.tripId
                + "' AND event_type = 'TRIP_DISPATCHED'")).isEqualTo("1");
    }

    @Test
    @DisplayName("a driver reads no invoices; the operator does")
    void driverCannotReadInvoices() throws Exception {
        asUser(DRIVER_ONE_AUTH, get("/api/v1/portal/invoices")).andExpect(status().isForbidden());
        asUser(OPERATOR_AUTH, get("/api/v1/portal/invoices")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("administration: a driver login is invited for a driver of the carrier, once; the drivers screen"
            + " shows it")
    void inviteDriverLogin() throws Exception {
        String driverFour = driver("CH-04", "Mario", "40404044");
        String body = "{\"email\":\"chofer.cuatro@example.invalid\",\"fullName\":\"Mario R\",\"roleCodes\":[\"%s\"],"
                + "\"carrierId\":\"" + carrier + "\",\"driverId\":\"" + driverFour + "\"}";
        // An operator role with a driver, and a driver role without one, would grant nothing: refused.
        asUser(ADMIN_AUTH, post("/api/v1/admin/users").contentType(MediaType.APPLICATION_JSON)
                .content(body.formatted("CARRIER_OPERATOR"))).andExpect(status().isBadRequest());
        asUser(ADMIN_AUTH, post("/api/v1/admin/users").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"x.y@example.invalid\",\"fullName\":\"X\",\"roleCodes\":[\"CARRIER_DRIVER\"],"
                        + "\"carrierId\":\"" + carrier + "\"}")).andExpect(status().isBadRequest());
        asUser(ADMIN_AUTH, post("/api/v1/admin/users").contentType(MediaType.APPLICATION_JSON)
                .content(body.formatted("CARRIER_DRIVER")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.driverId").value(driverFour))
                .andExpect(jsonPath("$.driverName").value("Ramírez, Mario"))
                .andExpect(jsonPath("$.roleCodes[0]").value("CARRIER_DRIVER"));
        // One driver, one login.
        asUser(ADMIN_AUTH, post("/api/v1/admin/users").contentType(MediaType.APPLICATION_JSON)
                .content(body.replace("chofer.cuatro", "otro.cuatro").formatted("CARRIER_DRIVER")))
                .andExpect(status().isConflict());
        asUser(ADMIN_AUTH, get("/api/v1/fleet/drivers/" + driverFour)).andExpect(status().isOk())
                .andExpect(jsonPath("$.linkedUser.email").value("chofer.cuatro@example.invalid"))
                .andExpect(jsonPath("$.linkedUser.active").value(true));
    }

    // -----------------------------------------------------------------------------------------

    private record Shipment(String tripId, String orderId, String shipmentNumber, String orderReference,
            String plate) {
    }

    /** A trip with one order, a carrier vehicle and the given driver, confirmed - never dispatched. */
    private Shipment confirmedShipment(String driverId) throws Exception {
        LocalDate date = LocalDate.now(LIMA).plusDays(1 + SEQUENCE.incrementAndGet() % 60);
        String order = order(date);
        String run = newRun(date);
        String trip = newTrip(run, date);
        asAdmin(post(TRIPS + "/" + trip + "/assignments").contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"" + order + "\"}")).andExpect(status().isOk());
        asAdmin(put(TRIPS + "/" + trip + "/driver").contentType(MediaType.APPLICATION_JSON)
                .content("{\"driverId\":\"" + driverId + "\",\"version\":" + version(trip) + "}"))
                .andExpect(status().isOk());
        asAdmin(post(PLANNING + "/runs/" + run + "/confirm").contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}")).andExpect(status().isOk());
        assertThat(value("SELECT status FROM tms.trip WHERE id = '" + trip + "'")).isEqualTo("CONFIRMED");
        return new Shipment(trip, order, value("SELECT shipment_number FROM tms.trip WHERE id = '" + trip + "'"),
                value("SELECT external_reference FROM tms.transport_order WHERE id = '" + order + "'"),
                value("SELECT v.license_plate FROM tms.trip t JOIN tms.vehicle v ON v.id = t.vehicle_id WHERE t.id = '"
                        + trip + "'"));
    }

    private void dispatchFromOffice(Shipment shipment) throws Exception {
        asAdmin(post(TRIPS + "/" + shipment.tripId + "/ready").contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":" + version(shipment.tripId) + "}")).andExpect(status().isOk());
        asAdmin(post(TRIPS + "/" + shipment.tripId + "/dispatch").contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":" + version(shipment.tripId) + "}")).andExpect(status().isOk());
        assertThat(value("SELECT dispatch_source FROM tms.trip WHERE id = '" + shipment.tripId + "'"))
                .isEqualTo("OPERATOR");
    }

    /** What a dispatch left behind, by kind: outbox events, timeline entries, bell alerts, order states. */
    private List<String> factsOf(String tripId) {
        List<String> facts = new ArrayList<>();
        facts.add("outbox=" + eventTypes("shipment_outbox_event", tripId));
        facts.add("timeline=" + eventTypes("transport_event", tripId));
        facts.add("alerts=" + value("SELECT coalesce(string_agg(type, ',' ORDER BY type), '')"
                + " FROM tms.notification WHERE entity_id = '" + tripId + "'"));
        facts.add("orders=" + value("SELECT string_agg(o.status, ',' ORDER BY o.status) FROM tms.transport_order o"
                + " JOIN tms.trip_order_assignment a ON a.order_id = o.id WHERE a.trip_id = '" + tripId + "'"));
        facts.add("audit=" + value("SELECT string_agg(action, ',' ORDER BY action) FROM tms.audit_event"
                + " WHERE aggregate_type = 'SHIPMENT' AND aggregate_id = '" + tripId + "'"));
        return facts;
    }

    private static String eventTypes(String table, String tripId) {
        return value("SELECT coalesce(string_agg(event_type, ',' ORDER BY event_type), '') FROM tms." + table
                + " WHERE trip_id = '" + tripId + "'");
    }

    private void warehouseDispatch(Shipment shipment) throws Exception {
        String reference = "SLS-DRV-" + SEQUENCE.incrementAndGet();
        String body = """
                {"sourceSystem":"EWM_EBIM","dispatchReference":"%s","revision":1,"transportReference":"%s",
                 "loadReference":"CRG-%s","warehouseCode":"CD01","actualDispatchAt":"%s",
                 "carrier":{"code":"TRSA","name":"Transportes SA"},"vehicle":{"licensePlate":"%s","type":"FURGON"},
                 "totals":{"handlingUnits":2,"weightKg":1000},
                 "orders":[{"externalSource":"SAPB1_PE","externalReference":"%s","warehouseOrderNumber":"ORR-1",
                   "status":"SHIPPED","handlingUnits":2,"weightKg":1000,
                   "lines":[{"lineNumber":1,"materialCode":"SKU-100","quantity":100,"uom":"UN","handlingUnitCode":"HU-1"}]}],
                 "document":{"format":"SLS","version":"LOGFIRE-1","contentType":"text/plain","content":"[H1]|CD01"}}
                """.formatted(reference, shipment.shipmentNumber, reference, OffsetDateTime.now(), shipment.plate,
                shipment.orderReference);
        mockMvc.perform(post("/integration/v1/dispatch-confirmations")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + warehouseToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
    }

    private void register(UUID auth, String token) throws Exception {
        asUser(auth, post("/api/v1/portal/devices").contentType(MediaType.APPLICATION_JSON)
                .content("{\"platform\":\"ANDROID\",\"registrationToken\":\"" + token + "\",\"appVersion\":\"1.0\"}"))
                .andExpect(status().isOk());
    }

    private ResultActions start(UUID auth, String tripId, String key, String body) throws Exception {
        AbstractMockHttpServletRequestBuilder<?> request = post(PORTAL + "/" + tripId + "/start")
                .contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) {
            request.header(ApiHeaders.IDEMPOTENCY_KEY, key);
        }
        return asUser(auth, request);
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

    private static String order(LocalDate serviceDate) {
        int number = SEQUENCE.incrementAndGet();
        String id = insertReturningId("INSERT INTO tms.transport_order (company_id, order_number, origin_id,"
                + " destination_id, service_date, status, total_weight_kg, total_volume_m3, total_pallets,"
                + " customer_name, external_source, external_reference) VALUES ('" + COMPANY + "', 'TO-DRV-"
                + String.format(Locale.ROOT, "%06d", number) + "', '" + origin + "', '" + destination + "', '"
                + serviceDate + "', 'READY_FOR_PLANNING', 1000, 10, 10, 'Cliente Uno SAC', 'SAPB1_PE', 'PED-DRV-"
                + number + "')");
        execute("INSERT INTO tms.transport_order_line (order_id, line_number, material_code, material_description,"
                + " quantity, uom) VALUES ('" + id + "', 1, 'SKU-100', 'Cemento', 100, 'UN')");
        return id;
    }

    private static String vehicle() {
        int number = SEQUENCE.incrementAndGet();
        String type = insertReturningId("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg,"
                + " max_volume_m3, max_pallets) VALUES ('" + COMPANY + "', 'DRV-TYPE-" + number
                + "', 'Type', 100000, 400, 1000)");
        return insertReturningId("INSERT INTO tms.vehicle (company_id, code, license_plate, carrier_id,"
                + " vehicle_type_id) VALUES ('" + COMPANY + "', 'DRV-VEH-" + number + "', '"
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

    /** One statement as the runtime role, scoped to the company and (when given) a carrier and a driver. */
    private static String asRuntimeRole(String carrierId, String driverId, String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl)) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                scopeTo(statement, carrierId, driverId);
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
    private static int rowsWrittenAsRuntimeRole(String carrierId, String driverId, String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl)) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                scopeTo(statement, carrierId, driverId);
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

    private static void scopeTo(java.sql.Statement statement, String carrierId, String driverId) throws SQLException {
        statement.execute("SELECT set_config('tms.company_id', '" + COMPANY + "', true), set_config('tms.carrier_id', '"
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
