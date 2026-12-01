package com.ebim.tms.tracking.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.TestJwts;
import com.ebim.tms.tracking.application.GpsPollingService;
import com.ebim.tms.tracking.domain.GpsWebhookSignature;
import com.ebim.tms.tracking.infrastructure.GpsPollClaims;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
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
 * GPS vendor connections end to end on a real PostgreSQL (V85, ADR-007 addendum): CRUD with tenant
 * isolation and write-only credentials; the generic webhook (signature, mapping, only vehicles on the
 * road, unknown devices listed); a Geotab poll against a local stand-in; and the poller's SKIP LOCKED
 * claim. Throughout: a position never moves a stop.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest(properties = {
    "tms.integration.webhooks.secret-key=gps-integration-test-key-0123456789abcdef",
    "tms.integration.webhooks.poll-interval=1h",
    "tms.gps.polling.enabled=true",
    "tms.gps.polling.tick=1h",
    "tms.gps.allow-insecure-endpoints=true",
    "tms.gps.allow-private-network-endpoints=true",
    "tms.gps.geotab.allowed-hosts=127.0.0.1"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(GpsProviderIntegrationTest.JwtDecoderOverride.class)
class GpsProviderIntegrationTest {

    private static final String GPS = "/api/v1/gps-connections";
    private static final String PLANNING = "/api/v1/planning";
    private static final String TRIPS = PLANNING + "/trips";
    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final String GEOTAB_PASSWORD = "Geotab-Pa55-word!";

    private static final UUID ORG_A = UUID.fromString("85858585-0000-4000-8000-0000000000a1");
    private static final UUID ORG_B = UUID.fromString("85858585-0000-4000-8000-0000000000b1");
    private static final UUID COMPANY_A = UUID.fromString("85858585-0000-4000-8000-0000000000a2");
    private static final UUID COMPANY_B = UUID.fromString("85858585-0000-4000-8000-0000000000b2");
    private static final UUID ADMIN_A = UUID.fromString("85858585-0000-4000-8000-0000000000a3");
    private static final UUID ADMIN_B = UUID.fromString("85858585-0000-4000-8000-0000000000b3");

    private static final AtomicInteger SEQUENCE = new AtomicInteger();
    private static final AtomicInteger DATES = new AtomicInteger();

    private static String jdbcUrl;
    private static String originA;
    private static String destinationA;
    private static String carrierA;
    private static HttpServer geotab;
    /** The Geotab stand-in reports this device at "now - 1 minute" on every DeviceStatusInfo. */
    private static volatile String geotabDevice = "b1";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private GpsPollingService pollingService;

    @Autowired
    private GpsPollClaims claims;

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
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_gps_providers");
        seed();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    @BeforeAll
    static void startGeotab() throws IOException {
        geotab = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        geotab.createContext("/apiv1", exchange -> {
            String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String answer;
            if (request.contains("\"Authenticate\"")) {
                answer = request.contains(GEOTAB_PASSWORD)
                        ? "{\"result\":{\"credentials\":{\"database\":\"acme\",\"sessionId\":\"S1\",\"userName\":\"api\"},"
                                + "\"path\":\"ThisServer\"}}"
                        : "{\"error\":{\"errors\":[{\"name\":\"InvalidUserException\"}]}}";
            } else if (request.contains("\"Device\"")) {
                answer = "{\"result\":[{\"id\":\"b1\",\"name\":\"Camión GPS-501\",\"licensePlate\":\"GPS-501\"},"
                        + "{\"id\":\"b2\",\"name\":\"Sin placa\"}]}";
            } else if (request.contains("\"DeviceStatusInfo\"")) {
                String at = Instant.now().minus(Duration.ofMinutes(1)).truncatedTo(ChronoUnit.SECONDS).toString();
                answer = "{\"result\":[{\"device\":{\"id\":\"" + geotabDevice + "\"},\"latitude\":-12.07,"
                        + "\"longitude\":-77.03,\"speed\":45,\"bearing\":90,\"dateTime\":\"" + at + "\"}]}";
            } else {
                answer = "{\"result\":[]}";
            }
            byte[] body = answer.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        geotab.start();
    }

    @AfterAll
    static void stopGeotab() {
        if (geotab != null) {
            geotab.stop(0);
        }
    }

    private static String geotabUrl() {
        return "http://127.0.0.1:" + geotab.getAddress().getPort();
    }

    private static void seed() {
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%1$s', 'GPS-ORG-A', 'GPS Org A'),
                                                                     ('%2$s', 'GPS-ORG-B', 'GPS Org B');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%3$s', '%1$s', 'GPS-A', 'Distribuidora GPS', 'America/Lima'),
                    ('%4$s', '%2$s', 'GPS-B', 'Otra Empresa', 'America/Lima');
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES
                    ('%5$s', 'gps.admin.a@example.invalid', 'GPS Admin A'),
                    ('%6$s', 'gps.admin.b@example.invalid', 'GPS Admin B');
                """.formatted(ORG_A, ORG_B, COMPANY_A, COMPANY_B, ADMIN_A, ADMIN_B));
        member("gps.admin.a@example.invalid", ORG_A, COMPANY_A);
        member("gps.admin.b@example.invalid", ORG_B, COMPANY_B);
        originA = insertReturningId("INSERT INTO tms.location (company_id, code, name, latitude, longitude) VALUES ('"
                + COMPANY_A + "', 'GPS-ORIGIN', 'CD Lima', -12.046, -77.042)");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + originA + "', 'ORIGIN')");
        destinationA = insertReturningId("INSERT INTO tms.location (company_id, code, name, latitude, longitude)"
                + " VALUES ('" + COMPANY_A + "', 'GPS-DEST', 'Cliente GPS', -12.12, -77.03)");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + destinationA + "', 'DESTINATION')");
        carrierA = insertReturningId("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type,"
                + " tax_id_value) VALUES ('" + COMPANY_A + "', 'GPS-CARR', 'Transportes GPS', 'RUC', '20100000035')");
    }

    // ------------------------------------------------------------------------------------------

    @Test
    @DisplayName("connections are per company, credentials are write-only and sealed, names are unique")
    void crudTenantIsolationAndSecrets() throws Exception {
        String body = """
                {"provider":"GEOTAB","displayName":"Geotab Lima","endpointUrl":"%s","pollIntervalSeconds":60,
                 "credentials":{"database":"acme","userName":"api@acme.pe","password":"%s"}}
                """.formatted(geotabUrl(), GEOTAB_PASSWORD);
        String created = perform(ADMIN_A, COMPANY_A, post(GPS).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.connection.provider").value("GEOTAB"))
                .andExpect(jsonPath("$.connection.accessConfigured").value(true))
                .andExpect(jsonPath("$.connection.sourceSlug").value("geotab"))
                .andExpect(jsonPath("$.webhookSecret").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.connection.id");
        assertThat(created).doesNotContain(GEOTAB_PASSWORD);
        String sealed = queryString("SELECT credential_ciphertext FROM tms.gps_provider_connection WHERE id = '" + id + "'");
        assertThat(sealed).doesNotContain(GEOTAB_PASSWORD).doesNotContain("api@acme.pe");

        String read = perform(ADMIN_A, COMPANY_A, get(GPS + "/" + id)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(read).doesNotContain(GEOTAB_PASSWORD).doesNotContain("ciphertext");
        perform(ADMIN_A, COMPANY_A, post(GPS).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());

        // Another tenant sees nothing and can touch nothing - 404, never 403.
        String listB = perform(ADMIN_B, COMPANY_B, get(GPS)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(listB).doesNotContain(id);
        perform(ADMIN_B, COMPANY_B, get(GPS + "/" + id)).andExpect(status().isNotFound());
        perform(ADMIN_B, COMPANY_B, put(GPS + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"robada\"}")).andExpect(status().isNotFound());
        perform(ADMIN_B, COMPANY_B, delete(GPS + "/" + id)).andExpect(status().isNotFound());
        perform(ADMIN_B, COMPANY_B, post(GPS + "/" + id + "/test")).andExpect(status().isNotFound());
        assertThat(countAs(COMPANY_B, "SELECT count(*) FROM tms.gps_provider_connection WHERE id = '" + id + "'"))
                .as("RLS: the runtime role bound to B does not see A's connection").isZero();
        assertThat(countAs(COMPANY_A, "SELECT count(*) FROM tms.gps_provider_connection WHERE id = '" + id + "'"))
                .isEqualTo(1);

        // An edit without credentials keeps the sealed one.
        perform(ADMIN_A, COMPANY_A, put(GPS + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Geotab Lima Norte\",\"endpointUrl\":\"" + geotabUrl()
                        + "\",\"pollIntervalSeconds\":120,\"credentials\":{\"password\":\"\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Geotab Lima Norte"))
                .andExpect(jsonPath("$.pollIntervalSeconds").value(120));
        assertThat(queryString("SELECT credential_ciphertext FROM tms.gps_provider_connection WHERE id = '" + id + "'"))
                .isEqualTo(sealed);
        perform(ADMIN_A, COMPANY_A, put(GPS + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"x\",\"pollIntervalSeconds\":5}")).andExpect(status().isBadRequest());

        // Security review NS-07: pointing the connection at another server takes the password again - the
        // sealed one would otherwise be delivered there by the next test or poll.
        String elsewhere = "http://127.0.0.1:" + (geotab.getAddress().getPort() + 1);
        perform(ADMIN_A, COMPANY_A, put(GPS + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Geotab Lima Norte\",\"endpointUrl\":\"" + elsewhere
                        + "\",\"pollIntervalSeconds\":120}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("password")));
        assertThat(queryString("SELECT endpoint_url FROM tms.gps_provider_connection WHERE id = '" + id + "'"))
                .isEqualTo(geotabUrl());
        assertThat(queryString("SELECT credential_ciphertext FROM tms.gps_provider_connection WHERE id = '" + id + "'"))
                .isEqualTo(sealed);

        // «Probar conexión»: the vendor's devices, with the auto-match by plate.
        String vehicle = vehicle("GPS-501");
        perform(ADMIN_A, COMPANY_A, post(GPS + "/" + id + "/test")).andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true))
                .andExpect(jsonPath("$.devices.length()").value(2))
                .andExpect(jsonPath("$.devices[0].externalDeviceId").value("b1"))
                .andExpect(jsonPath("$.devices[0].suggestedVehicleId").value(vehicle));

        // A generic webhook's secret is shown once, on creation, and never again.
        String webhook = perform(ADMIN_A, COMPANY_A, post(GPS).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"GENERIC_WEBHOOK\",\"displayName\":\"Sitrack\",\"sourceSlug\":\"sitrack\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.connection.webhookPath").exists())
                .andReturn().getResponse().getContentAsString();
        String secret = JsonPath.read(webhook, "$.webhookSecret");
        assertThat(secret).startsWith(GpsWebhookSignature.SECRET_PREFIX);
        String all = perform(ADMIN_A, COMPANY_A, get(GPS)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(all).doesNotContain(secret).doesNotContain(GEOTAB_PASSWORD);
        perform(ADMIN_A, COMPANY_A, post(GPS).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"GENERIC_WEBHOOK\",\"displayName\":\"Spoof\",\"sourceSlug\":\"carrier-portal\"}"))
                .andExpect(status().isBadRequest());

        perform(ADMIN_A, COMPANY_A, delete(GPS + "/" + id)).andExpect(status().isNoContent());
        perform(ADMIN_A, COMPANY_A, get(GPS + "/" + id)).andExpect(status().isNotFound());
        assertThat(count("SELECT count(*) FROM tms.audit_event WHERE aggregate_type = 'GPS_PROVIDER_CONNECTION'"
                + " AND aggregate_id = '" + id + "'")).isGreaterThanOrEqualTo(3);
    }

    @Test
    @DisplayName("a signed push stores positions of mapped vehicles on the road only; nothing moves a stop")
    void genericWebhookEndToEnd() throws Exception {
        String created = perform(ADMIN_A, COMPANY_A, post(GPS).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"provider":"GENERIC_WEBHOOK","displayName":"Wisetrack push","sourceSlug":"wisetrack",
                                 "fieldMapping":{"itemsPath":"events","deviceId":"imei","latitude":"lat",
                                                 "longitude":"lng","recordedAt":"ts","timeFormat":"EPOCH_SECONDS"}}
                                """))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.connection.id");
        String secret = JsonPath.read(created, "$.webhookSecret");

        String onRoad = dispatchedTrip("WSE-" + SEQUENCE.incrementAndGet());
        String onRoadVehicle = queryString("SELECT vehicle_id FROM tms.trip WHERE id = '" + onRoad + "'");
        String parked = vehicle("PRK-" + String.format(Locale.ROOT, "%03d", SEQUENCE.incrementAndGet()));
        perform(ADMIN_A, COMPANY_A, put(GPS + "/" + id + "/devices").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"devices\":[{\"externalDeviceId\":\"IMEI-ROAD\",\"vehicleId\":\"" + onRoadVehicle
                                + "\"},{\"externalDeviceId\":\"IMEI-PARKED\",\"vehicleId\":\"" + parked + "\"}]}"))
                .andExpect(status().isOk());

        long at = Instant.now().minusSeconds(90).getEpochSecond();
        String push = "{\"events\":[{\"imei\":\"IMEI-ROAD\",\"lat\":-12.08,\"lng\":-77.035,\"ts\":" + at + "},"
                + "{\"imei\":\"IMEI-PARKED\",\"lat\":-12.1,\"lng\":-77.1,\"ts\":" + at + "},"
                + "{\"imei\":\"IMEI-NEW\",\"lat\":-12.2,\"lng\":-77.2,\"ts\":" + at + "}]}";

        webhook(id, push, "t=1,v1=00").andExpect(status().isUnauthorized());
        webhook(id, push, GpsWebhookSignature.header("tmsg_wrong", Instant.now().getEpochSecond(),
                push.getBytes(StandardCharsets.UTF_8))).andExpect(status().isUnauthorized());
        webhook(UUID.randomUUID().toString(), push, sign(secret, push)).andExpect(status().isUnauthorized());

        webhook(id, push, sign(secret, push)).andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(3))
                .andExpect(jsonPath("$.recorded").value(1))
                .andExpect(jsonPath("$.notOnRoad").value(1))
                .andExpect(jsonPath("$.unknownDevices").value(1));
        assertThat(queryString("SELECT provider || '|' || external_vehicle_reference FROM tms.tracking_position"
                + " WHERE trip_id = '" + onRoad + "'")).isEqualTo("wisetrack|IMEI-ROAD");
        assertThat(count("SELECT count(*) FROM tms.tracking_position WHERE provider = 'wisetrack'")).isEqualTo(1);
        // The same push again: a duplicate, stored once.
        webhook(id, push, sign(secret, push)).andExpect(status().isOk())
                .andExpect(jsonPath("$.recorded").value(0)).andExpect(jsonPath("$.duplicates").value(1));

        // The unknown device is listed for mapping, without a vehicle.
        String devices = perform(ADMIN_A, COMPANY_A, get(GPS + "/" + id + "/devices")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(devices, "$.devices[*].externalDeviceId"))
                .containsExactlyInAnyOrder("IMEI-ROAD", "IMEI-PARKED", "IMEI-NEW");
        assertThat(count("SELECT count(*) FROM tms.gps_device_mapping WHERE connection_id = '" + id
                + "' AND external_device_id = 'IMEI-NEW' AND vehicle_id IS NULL")).isEqualTo(1);

        // ADR-007: a position moves nothing.
        assertThat(queryString("SELECT status FROM tms.trip WHERE id = '" + onRoad + "'")).isEqualTo("IN_TRANSIT");
        assertThat(queryString("SELECT string_agg(DISTINCT execution_status, ',') FROM tms.trip_stop WHERE trip_id = '"
                + onRoad + "'")).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("the poller claims a due Geotab account once, stores its on-road vehicle's position, and records OK")
    void geotabPollEndToEnd() throws Exception {
        String trip = dispatchedTrip("GEO-" + SEQUENCE.incrementAndGet());
        String vehicle = queryString("SELECT vehicle_id FROM tms.trip WHERE id = '" + trip + "'");
        String created = perform(ADMIN_A, COMPANY_A, post(GPS).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"provider":"GEOTAB","displayName":"Geotab poll %d","endpointUrl":"%s",
                                 "credentials":{"database":"acme","userName":"api","password":"%s"}}
                                """.formatted(SEQUENCE.incrementAndGet(), geotabUrl(), GEOTAB_PASSWORD)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.connection.id");
        String device = "geo-" + SEQUENCE.incrementAndGet();
        geotabDevice = device;
        perform(ADMIN_A, COMPANY_A, put(GPS + "/" + id + "/devices").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"devices\":[{\"externalDeviceId\":\"" + device + "\",\"vehicleId\":\"" + vehicle + "\"}]}"))
                .andExpect(status().isOk());

        assertThat(pollingService.pollDue()).isGreaterThanOrEqualTo(1);

        assertThat(queryString("SELECT last_poll_status FROM tms.gps_provider_connection WHERE id = '" + id + "'"))
                .isEqualTo("OK");
        assertThat(count("SELECT count(*) FROM tms.tracking_position WHERE trip_id = '" + trip
                + "' AND provider = 'geotab'")).isEqualTo(1);
        assertThat(queryString("SELECT poll_lease_until IS NULL AND next_poll_at > now() FROM"
                + " tms.gps_provider_connection WHERE id = '" + id + "'")).isEqualTo("t");
        // Not due again until its interval has passed: a second pass leaves it alone.
        pollingService.pollDue();
        assertThat(count("SELECT count(*) FROM tms.tracking_position WHERE trip_id = '" + trip + "'")).isEqualTo(1);
        assertThat(queryString("SELECT string_agg(DISTINCT execution_status, ',') FROM tms.trip_stop WHERE trip_id = '"
                + trip + "'")).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("claiming is SKIP LOCKED: a row another instance holds is skipped, and a claimed row is not due again")
    void claimSkipsLockedRows() throws Exception {
        String id = insertReturningId("INSERT INTO tms.gps_provider_connection (company_id, provider, display_name,"
                + " source_slug, endpoint_url, credential_ciphertext, poll_interval_seconds) VALUES ('" + COMPANY_B
                + "', 'WIALON', 'Claim test " + SEQUENCE.incrementAndGet() + "', 'wialon', 'https://hst-api.wialon.com',"
                + " 'opaque', 300)");
        try (Connection other = PostgresTestDatabase.connect(jdbcUrl)) {
            other.setAutoCommit(false);
            try (var statement = other.createStatement()) {
                statement.execute("SELECT id FROM tms.gps_provider_connection WHERE id = '" + id + "' FOR UPDATE");
            }
            assertThat(claims.claimDue(50, Duration.ofMinutes(2))).extracting(GpsPollClaims.Claim::connectionId)
                    .doesNotContain(UUID.fromString(id));
            other.rollback();
        }
        assertThat(claims.claimDue(50, Duration.ofMinutes(2))).extracting(GpsPollClaims.Claim::connectionId)
                .contains(UUID.fromString(id));
        assertThat(claims.claimDue(50, Duration.ofMinutes(2))).extracting(GpsPollClaims.Claim::connectionId)
                .doesNotContain(UUID.fromString(id));
        // Leave nothing due for the other tests' poll passes.
        execute("UPDATE tms.gps_provider_connection SET enabled = false WHERE id = '" + id + "'");
    }

    // ------------------------------------------------------------------------------------------

    private ResultActions webhook(String connectionId, String body, String signature) throws Exception {
        return mockMvc.perform(post("/integration/v1/gps/" + connectionId + "/positions")
                .contentType(MediaType.APPLICATION_JSON).content(body)
                .header(GpsWebhookSignature.HEADER, signature));
    }

    private static String sign(String secret, String body) {
        return GpsWebhookSignature.header(secret, Instant.now().getEpochSecond(), body.getBytes(StandardCharsets.UTF_8));
    }

    private ResultActions perform(UUID authUser, UUID company, MockHttpServletRequestBuilder builder) throws Exception {
        return mockMvc.perform(builder.header("Authorization", "Bearer " + TestJwts.validFor(authUser))
                .header(ApiHeaders.COMPANY_ID, company.toString()));
    }

    /** A trip of company A, dispatched (IN_TRANSIT) in MANUAL mode, with one order and one stop. */
    private String dispatchedTrip(String plate) throws Exception {
        LocalDate date = LocalDate.of(2026, 6, 1).plusDays(DATES.incrementAndGet());
        String order = order(date);
        String run = JsonPath.read(perform(ADMIN_A, COMPANY_A, post(PLANNING + "/runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"originId\":\"" + originA + "\",\"planningDate\":\"" + date + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.run.id");
        String departure = date.atTime(8, 0).atZone(LIMA).toOffsetDateTime().toString();
        String trip = JsonPath.read(perform(ADMIN_A, COMPANY_A, post(PLANNING + "/runs/" + run + "/trips")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleId\":\"" + vehicle(plate) + "\",\"plannedDepartureAt\":\"" + departure
                                + "\",\"version\":0}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.trip.id");
        perform(ADMIN_A, COMPANY_A, post(TRIPS + "/" + trip + "/assignments").contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"" + order + "\"}")).andExpect(status().isOk());
        perform(ADMIN_A, COMPANY_A, post(PLANNING + "/runs/" + run + "/confirm").contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}")).andExpect(status().isOk());
        transition(trip, "ready");
        transition(trip, "dispatch");
        assertThat(queryString("SELECT status FROM tms.trip WHERE id = '" + trip + "'")).isEqualTo("IN_TRANSIT");
        return trip;
    }

    private void transition(String trip, String action) throws Exception {
        Number version = JsonPath.read(perform(ADMIN_A, COMPANY_A, get(TRIPS + "/" + trip)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.trip.version");
        perform(ADMIN_A, COMPANY_A, post(TRIPS + "/" + trip + "/" + action).contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":" + version.longValue() + "}")).andExpect(status().isOk());
    }

    private static String vehicle(String plate) {
        int number = SEQUENCE.incrementAndGet();
        String type = insertReturningId("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg,"
                + " max_volume_m3, max_pallets) VALUES ('" + COMPANY_A + "', 'GPS-TYPE-" + number
                + "', 'GPS type', 100000, 400, 1000)");
        return insertReturningId("INSERT INTO tms.vehicle (company_id, code, license_plate, carrier_id,"
                + " vehicle_type_id) VALUES ('" + COMPANY_A + "', 'GPS-VEH-" + number + "', '" + plate + "', '"
                + carrierA + "', '" + type + "')");
    }

    private static String order(LocalDate serviceDate) {
        String id = UUID.randomUUID().toString();
        execute("INSERT INTO tms.transport_order (id, company_id, order_number, origin_id, destination_id,"
                + " service_date, status, external_source, external_reference, total_weight_kg, total_volume_m3,"
                + " total_pallets) VALUES ('" + id + "', '" + COMPANY_A + "', 'TO-GPS-"
                + String.format(Locale.ROOT, "%06d", SEQUENCE.incrementAndGet()) + "', '" + originA + "', '"
                + destinationA + "', '" + serviceDate + "', 'READY_FOR_PLANNING', 'ERP', 'PED-" + id.substring(0, 8)
                + "', 100, 1, 1)");
        return id;
    }

    private static void member(String email, UUID organization, UUID company) {
        execute("""
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%2$s', '%3$s' FROM tms.app_user WHERE email = '%1$s';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = '%1$s'
                JOIN tms.role r ON r.code = 'COMPANY_ADMIN'
                WHERE m.company_id = '%3$s';
                """.formatted(email, organization, company));
    }

    /** One count as {@code tms_app} bound to a company, the way a request runs. */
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
        return queryString(sql + " RETURNING id");
    }

    private static String queryString(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl);
                var statement = connection.createStatement();
                var resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getString(1);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not query the GPS fixture: " + sql, failed);
        }
    }

    private static void execute(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl); var statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not seed the GPS fixture", failed);
        }
    }
}
