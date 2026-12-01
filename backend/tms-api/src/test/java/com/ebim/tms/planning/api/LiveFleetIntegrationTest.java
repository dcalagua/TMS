package com.ebim.tms.planning.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.integration.domain.IntegrationSecrets;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.TestJwts;
import com.jayway.jsonpath.JsonPath;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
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
 * ADR-033 end to end: a carrier user's phone shares its position while the trip is on the road,
 * through the tracking intake (provider {@code carrier-portal}); the office reads it on
 * {@code GET /monitoring/live-fleet} with the next stop, a live ETA and a state; a replay of the same
 * key stores nothing twice; another carrier cannot report against the trip and - as the runtime
 * role, V81's policy - cannot read its positions. Nothing moves: the stop stays {@code PENDING}.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(LiveFleetIntegrationTest.JwtDecoderOverride.class)
class LiveFleetIntegrationTest {

    private static final String PLANNING = "/api/v1/planning";
    private static final String TRIPS = PLANNING + "/trips";
    private static final String PORTAL = "/api/v1/portal/trips";
    private static final String LIVE = "/api/v1/monitoring/live-fleet";
    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    private static final UUID ORGANIZATION = UUID.fromString("81818181-0000-4000-8000-000000000001");
    private static final UUID COMPANY = UUID.fromString("81818181-0000-4000-8000-0000000000c1");
    private static final UUID ADMIN_AUTH = UUID.fromString("81818181-0000-4000-8000-0000000000e1");
    private static final UUID CARRIER_A_AUTH = UUID.fromString("81818181-0000-4000-8000-0000000000e2");
    private static final UUID CARRIER_B_AUTH = UUID.fromString("81818181-0000-4000-8000-0000000000e3");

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
    static void properties(DynamicPropertyRegistry registry) {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_live_fleet");
        seed();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
        registry.add("tms.integration.webhooks.poll-interval", () -> "1h");
    }

    private static void seed() {
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%1$s', 'LFM-ORG', 'Live Fleet Org');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%2$s', '%1$s', 'LFM-A', 'Live Fleet Company', 'America/Lima');
                INSERT INTO tms.company_settings (company_id, dispatch_confirmation_mode)
                    VALUES ('%2$s', 'EXTERNAL_REQUIRED');
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES
                    ('%3$s', 'lfm.admin@example.invalid', 'Office Admin');
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%1$s', '%2$s' FROM tms.app_user WHERE email = 'lfm.admin@example.invalid';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = 'lfm.admin@example.invalid'
                JOIN tms.role r ON r.code = 'COMPANY_ADMIN';
                """.formatted(ORGANIZATION, COMPANY, ADMIN_AUTH));
        origin = insertReturningId("INSERT INTO tms.location (company_id, code, name, external_system,"
                + " external_reference, latitude, longitude) VALUES ('" + COMPANY + "', 'CD-LIMA', 'CD Lima', 'EWM',"
                + " 'CD01', -12.046374, -77.042793)");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + origin + "', 'ORIGIN')");
        destination = insertReturningId("INSERT INTO tms.location (company_id, code, name, latitude, longitude)"
                + " VALUES ('" + COMPANY + "', 'CLIENTE-1', 'Cliente Uno', -12.121, -77.030)");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + destination + "', 'DESTINATION')");
        carrierA = insertReturningId("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type,"
                + " tax_id_value) VALUES ('" + COMPANY + "', 'TRSA', 'Transportes SA', 'RUC', '20100000019')");
        carrierB = insertReturningId("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type,"
                + " tax_id_value) VALUES ('" + COMPANY + "', 'TRSB', 'Transportes SB', 'RUC', '20100000027')");
        carrierUser(CARRIER_A_AUTH, "chofer.lfm.a@example.invalid", carrierA);
        carrierUser(CARRIER_B_AUTH, "chofer.lfm.b@example.invalid", carrierB);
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
    @DisplayName("the carrier's phone position reaches the office's live map with a live ETA; a replay stores nothing twice")
    void phonePositionReachesTheLiveMap() throws Exception {
        Shipment shipment = dispatchedShipment(carrierA);
        String key = UUID.randomUUID().toString();
        String at = OffsetDateTime.now().minusMinutes(1).truncatedTo(ChronoUnit.SECONDS).toString();
        String body = "{\"source\":\"PORTAL_WEB\",\"positions\":[{\"recordedAt\":\"" + at + "\",\"latitude\":-12.080,"
                + "\"longitude\":-77.035,\"accuracyM\":12,\"speedKph\":32.5,\"headingDegrees\":170,\"batteryPercent\":81}]}";

        positions(CARRIER_A_AUTH, shipment.tripId, key, body).andExpect(status().isOk())
                .andExpect(jsonPath("$.recorded").value(1))
                .andExpect(jsonPath("$.skipped").value(0));
        // The offline queue resends the same point with the same key: nothing new.
        positions(CARRIER_A_AUTH, shipment.tripId, key, body).andExpect(status().isOk())
                .andExpect(jsonPath("$.recorded").value(0))
                .andExpect(jsonPath("$.skipped").value(1));
        assertThat(value("SELECT count(*) FROM tms.tracking_position WHERE trip_id = '" + shipment.tripId + "'"))
                .isEqualTo("1");
        assertThat(value("SELECT provider || '|' || correlation_reference FROM tms.tracking_position WHERE trip_id = '"
                + shipment.tripId + "'")).isEqualTo("carrier-portal|" + key);

        // The driver app's backlog after a tunnel: older than the live point, out of order, still stored.
        String early = OffsetDateTime.now().minusMinutes(20).truncatedTo(ChronoUnit.SECONDS).toString();
        String earlier = OffsetDateTime.now().minusMinutes(25).truncatedTo(ChronoUnit.SECONDS).toString();
        positions(CARRIER_A_AUTH, shipment.tripId, UUID.randomUUID().toString(), "{\"source\":\"ANDROID_APP\","
                + "\"positions\":[{\"recordedAt\":\"" + early + "\",\"latitude\":-12.06,\"longitude\":-77.04},"
                + "{\"recordedAt\":\"" + earlier + "\",\"latitude\":-12.05,\"longitude\":-77.04}]}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.recorded").value(2));
        positions(CARRIER_A_AUTH, shipment.tripId, UUID.randomUUID().toString(), "{\"source\":\"PORTAL_WEB\","
                + "\"positions\":[{\"recordedAt\":\"" + early + "\",\"latitude\":-12.06,\"longitude\":-77.04}]}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.recorded").value(1));
        assertThat(value("SELECT count(*) FROM tms.tracking_position WHERE trip_id = '" + shipment.tripId
                + "' AND provider = 'carrier-app'")).isEqualTo("2");

        String fleet = asAdmin(get(LIVE)).andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshSeconds").value(25))
                .andReturn().getResponse().getContentAsString();
        List<Object> mine = JsonPath.read(fleet, "$.vehicles[?(@.tripId == '" + shipment.tripId + "')]");
        assertThat(mine).hasSize(1);
        String prefix = "$.vehicles[?(@.tripId == '" + shipment.tripId + "')]";
        assertThat(JsonPath.<List<String>>read(fleet, prefix + ".signal")).containsExactly("LIVE");
        assertThat(JsonPath.<List<String>>read(fleet, prefix + ".position.source")).containsExactly("carrier-portal");
        assertThat(JsonPath.<List<String>>read(fleet, prefix + ".carrierName")).containsExactly("Transportes SA");
        assertThat(JsonPath.<List<String>>read(fleet, prefix + ".nextStop.name")).containsExactly("Cliente Uno");
        assertThat(JsonPath.<List<String>>read(fleet, prefix + ".nextStop.etaBasis")).containsExactly("LIVE_POSITION");
        assertThat(JsonPath.<List<String>>read(fleet, prefix + ".nextStop.etaSource")).containsExactly("FALLBACK");
        assertThat(JsonPath.<List<String>>read(fleet, prefix + ".state")).containsExactly("ON_TIME");
        assertThat(JsonPath.<List<Integer>>read(fleet, prefix + ".stopsTotal")).containsExactly(1);

        asAdmin(get(LIVE + "/" + shipment.tripId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicle.shipmentNumber").value(shipment.shipmentNumber))
                .andExpect(jsonPath("$.origin.name").value("CD Lima"))
                .andExpect(jsonPath("$.stops.length()").value(1))
                .andExpect(jsonPath("$.stops[0].executionStatus").value("PENDING"))
                .andExpect(jsonPath("$.track.length()").value(4))
                .andExpect(jsonPath("$.nextStopOrders[0].orderId").value(shipment.orderId));

        // ADR-007: a position moves nothing. The stop is still pending, the timeline has no entry.
        assertThat(value("SELECT execution_status FROM tms.trip_stop WHERE trip_id = '" + shipment.tripId + "'"))
                .isEqualTo("PENDING");
        assertThat(value("SELECT count(*) FROM tms.transport_event WHERE trip_id = '" + shipment.tripId
                + "' AND event_type = 'ARRIVED_AT_STOP'")).isEqualTo("0");
    }

    @Test
    @DisplayName("only the trip's own carrier reports positions, with a key; another carrier cannot read them (V81)")
    void carrierBoundary() throws Exception {
        Shipment shipment = dispatchedShipment(carrierA);
        String at = OffsetDateTime.now().minusMinutes(2).truncatedTo(ChronoUnit.SECONDS).toString();
        String body = "{\"positions\":[{\"occurredAt\":\"" + at + "\",\"latitude\":-12.07,\"longitude\":-77.04}]}";

        positions(CARRIER_B_AUTH, shipment.tripId, UUID.randomUUID().toString(), body).andExpect(status().isNotFound());
        positions(ADMIN_AUTH, shipment.tripId, UUID.randomUUID().toString(), body).andExpect(status().isForbidden());
        positions(CARRIER_A_AUTH, shipment.tripId, null, body).andExpect(status().isBadRequest());
        positions(CARRIER_A_AUTH, shipment.tripId, UUID.randomUUID().toString(), "{\"positions\":[]}")
                .andExpect(status().isBadRequest());
        positions(CARRIER_A_AUTH, shipment.tripId, UUID.randomUUID().toString(), body).andExpect(status().isOk())
                .andExpect(jsonPath("$.recorded").value(1));

        String countSql = "SELECT count(*) FROM tms.tracking_position WHERE trip_id = '" + shipment.tripId + "'";
        assertThat(asRuntimeRole(carrierA, countSql)).isEqualTo("1");
        assertThat(asRuntimeRole(carrierB, countSql)).isEqualTo("0");
        assertThat(asRuntimeRole(null, countSql)).isEqualTo("1");

        // The live map is the office's: a carrier user holds no monitoring.transport:read.
        asCarrier(CARRIER_A_AUTH, get(LIVE)).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("a trip on the road with no position is listed as 'no signal', never placed on the map")
    void noPositionIsNoSignal() throws Exception {
        Shipment shipment = dispatchedShipment(carrierA);
        String fleet = asAdmin(get(LIVE)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String prefix = "$.vehicles[?(@.tripId == '" + shipment.tripId + "')]";
        assertThat(JsonPath.<List<String>>read(fleet, prefix + ".signal")).containsExactly("NONE");
        assertThat(JsonPath.<List<Object>>read(fleet, prefix + ".position")).hasSize(1).containsOnlyNulls();
        assertThat(JsonPath.<List<Object>>read(fleet, prefix + ".nextStop.etaBasis")).hasSize(1).containsOnlyNulls();
        asAdmin(get(LIVE + "/" + UUID.randomUUID())).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("the office sees whether the truck has its own GPS; the portal sees whether a GPS is reporting")
    void gpsFlagAndPortalLocationFeed() throws Exception {
        Shipment shipment = dispatchedShipment(carrierA);
        String vehicleId = value("SELECT vehicle_id FROM tms.trip WHERE id = '" + shipment.tripId + "'");
        String officePrefix = "$.vehicles[?(@.tripId == '" + shipment.tripId + "')]";
        String portalPrefix = "$[?(@.tripId == '" + shipment.tripId + "')]";

        // No device mapped, no position: the truck has no GPS and nothing reports it.
        String fleet = asAdmin(get(LIVE)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Boolean>>read(fleet, officePrefix + ".vehicleHasGps")).containsExactly(false);
        String mine = asCarrier(CARRIER_A_AUTH, get(PORTAL + "?days=60")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Boolean>>read(mine, portalPrefix + ".locationFeed.gpsReporting")).containsExactly(false);
        assertThat(JsonPath.<List<Object>>read(mine, portalPrefix + ".locationFeed.lastPositionSource"))
                .hasSize(1).containsOnlyNulls();

        // The driver shares from the phone: the portal says the last position is the device's.
        String at = OffsetDateTime.now().minusMinutes(1).truncatedTo(ChronoUnit.SECONDS).toString();
        positions(CARRIER_A_AUTH, shipment.tripId, UUID.randomUUID().toString(), "{\"source\":\"PORTAL_WEB\","
                + "\"positions\":[{\"recordedAt\":\"" + at + "\",\"latitude\":-12.08,\"longitude\":-77.03}]}")
                .andExpect(status().isOk());
        mine = asCarrier(CARRIER_A_AUTH, get(PORTAL + "?days=60")).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(mine, portalPrefix + ".locationFeed.lastPositionSource"))
                .containsExactly("DEVICE");
        assertThat(JsonPath.<List<Boolean>>read(mine, portalPrefix + ".locationFeed.gpsReporting")).containsExactly(false);

        // A device mapped to the truck on an enabled connection: the office now knows it has a GPS.
        String connection = insertReturningId("INSERT INTO tms.gps_provider_connection (company_id, provider,"
                + " display_name, source_slug, endpoint_url, credential_ciphertext, poll_interval_seconds) VALUES ('"
                + COMPANY + "', 'WIALON', 'LFM GPS " + SEQUENCE.incrementAndGet() + "', 'wialon-lfm-"
                + SEQUENCE.get() + "', 'https://hst-api.wialon.com', 'opaque', 300)");
        execute("INSERT INTO tms.gps_device_mapping (company_id, connection_id, external_device_id, vehicle_id)"
                + " VALUES ('" + COMPANY + "', '" + connection + "', 'DEV-" + SEQUENCE.incrementAndGet() + "', '"
                + vehicleId + "')");
        fleet = asAdmin(get(LIVE)).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Boolean>>read(fleet, officePrefix + ".vehicleHasGps")).containsExactly(true);
        // V85: a carrier session never reads the shipper's telematics accounts.
        assertThat(asRuntimeRole(carrierA, "SELECT count(*) FROM tms.gps_device_mapping WHERE vehicle_id = '"
                + vehicleId + "'")).isEqualTo("0");

        // The vendor feed reports: the portal now says the truck's GPS is reporting.
        execute("INSERT INTO tms.tracking_position (company_id, trip_id, occurred_at, latitude, longitude, provider)"
                + " VALUES ('" + COMPANY + "', '" + shipment.tripId + "', now(), -12.07, -77.03, 'wialon')");
        mine = asCarrier(CARRIER_A_AUTH, get(PORTAL + "?days=60")).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Boolean>>read(mine, portalPrefix + ".locationFeed.gpsReporting")).containsExactly(true);
        assertThat(JsonPath.<List<String>>read(mine, portalPrefix + ".locationFeed.lastPositionSource"))
                .containsExactly("GPS");

        // Switching the connection off takes the GPS away from the office's view.
        execute("UPDATE tms.gps_provider_connection SET enabled = false WHERE id = '" + connection + "'");
        fleet = asAdmin(get(LIVE)).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Boolean>>read(fleet, officePrefix + ".vehicleHasGps")).containsExactly(false);
    }

    // -----------------------------------------------------------------------------------------

    private record Shipment(String tripId, String orderId, String orderNumber, String shipmentNumber,
            String orderReference, String plate) {
    }

    private ResultActions positions(UUID auth, String tripId, String key, String body) throws Exception {
        AbstractMockHttpServletRequestBuilder<?> request = post(PORTAL + "/" + tripId + "/positions")
                .contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) {
            request.header(ApiHeaders.IDEMPOTENCY_KEY, key);
        }
        return asCarrier(auth, request);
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
                value("SELECT order_number FROM tms.transport_order WHERE id = '" + order + "'"),
                value("SELECT shipment_number FROM tms.trip WHERE id = '" + trip + "'"),
                value("SELECT external_reference FROM tms.transport_order WHERE id = '" + order + "'"),
                value("SELECT v.license_plate FROM tms.trip t JOIN tms.vehicle v ON v.id = t.vehicle_id WHERE t.id = '"
                        + trip + "'"));
        dispatch(shipment);
        assertThat(value("SELECT status FROM tms.trip WHERE id = '" + trip + "'")).isEqualTo("IN_TRANSIT");
        return shipment;
    }

    private void dispatch(Shipment shipment) throws Exception {
        String reference = "SLS-LFM-" + SEQUENCE.incrementAndGet();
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
                + " customer_name, external_source, external_reference) VALUES ('" + COMPANY + "', 'TO-LFM-"
                + String.format(Locale.ROOT, "%06d", number) + "', '" + origin + "', '" + destination + "', '"
                + serviceDate + "', 'READY_FOR_PLANNING', 1000, 10, 10, 'Cliente Uno SAC', 'SAPB1_PE', 'PED-LFM-"
                + number + "')");
        execute("INSERT INTO tms.transport_order_line (order_id, line_number, material_code, material_description,"
                + " quantity, uom) VALUES ('" + id + "', 1, 'SKU-100', 'Cemento', 100, 'UN')");
        return id;
    }

    private static String vehicle(String carrier) {
        int number = SEQUENCE.incrementAndGet();
        String type = insertReturningId("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg,"
                + " max_volume_m3, max_pallets) VALUES ('" + COMPANY + "', 'LFM-TYPE-" + number
                + "', 'Type', 100000, 400, 1000)");
        return insertReturningId("INSERT INTO tms.vehicle (company_id, code, license_plate, carrier_id,"
                + " vehicle_type_id) VALUES ('" + COMPANY + "', 'LFM-VEH-" + number + "', '"
                + String.format(Locale.ROOT, "L%02d-%03d", number % 100, number) + "', '" + carrier + "', '" + type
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

    /** One statement as the runtime role, scoped to the company and (when given) a carrier. */
    private static String asRuntimeRole(String carrier, String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl)) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                statement.execute("SELECT set_config('tms.company_id', '" + COMPANY + "', true), set_config("
                        + "'tms.carrier_id', '" + (carrier == null ? "" : carrier) + "', true)");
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
