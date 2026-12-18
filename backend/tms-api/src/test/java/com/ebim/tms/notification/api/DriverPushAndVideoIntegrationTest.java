package com.ebim.tms.notification.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
import java.io.IOException;
import java.nio.file.Files;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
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
 * V88 end to end: phone registration for driver push (idempotent on the token, held to the carrier by the
 * service and by RLS), the pushes the office's chat and the warehouse dispatch queue, the worker that sends
 * them and revokes a dead token - and video as proof of delivery and of an incident.
 *
 * <p>The push port is a recording stub ({@link PushStub}): nothing reaches Firebase. The FCM wire format
 * itself is {@code FcmPushAdapterTest}'s business.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DriverPushAndVideoIntegrationTest.Overrides.class)
class DriverPushAndVideoIntegrationTest {

    private static final String PLANNING = "/api/v1/planning";
    private static final String TRIPS = PLANNING + "/trips";
    private static final String PORTAL = "/api/v1/portal/trips";
    private static final String DEVICES = "/api/v1/portal/devices";
    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    private static final UUID ORGANIZATION = UUID.fromString("89898989-0000-4000-8000-000000000001");
    private static final UUID COMPANY = UUID.fromString("89898989-0000-4000-8000-0000000000c1");
    private static final UUID ADMIN_AUTH = UUID.fromString("89898989-0000-4000-8000-0000000000e1");
    private static final UUID CARRIER_A_AUTH = UUID.fromString("89898989-0000-4000-8000-0000000000e2");
    private static final UUID CARRIER_B_AUTH = UUID.fromString("89898989-0000-4000-8000-0000000000e3");
    private static final UUID CARRIER_A2_AUTH = UUID.fromString("89898989-0000-4000-8000-0000000000e4");

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private static String jdbcUrl;
    private static String origin;
    private static String destination;
    private static String carrierA;
    private static String carrierB;
    private static String warehouseToken;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DriverPushDispatchService dispatcher;

    @Autowired
    private PushStub push;

    /** Records every send; a token starting with {@code dead-} is one FCM no longer knows. */
    static class PushStub implements PushNotificationPort {

        final List<String> tokens = new CopyOnWriteArrayList<>();
        final List<PushMessage> messages = new CopyOnWriteArrayList<>();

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
            messages.add(message);
            return registrationToken.startsWith("dead-") ? PushResult.invalidToken("UNREGISTERED")
                    : PushResult.sent("projects/x/messages/" + tokens.size());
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
    static void properties(DynamicPropertyRegistry registry) throws IOException {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_driver_push_video");
        seed();
        String root = Files.createTempDirectory("tms-push-video-evidence").toAbsolutePath().toString();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
        registry.add("tms.storage.evidence.mode", () -> "LOCAL");
        registry.add("tms.storage.evidence.root", () -> root);
        registry.add("tms.storage.evidence.max-video-size", () -> "64KB");
    }

    private static void seed() {
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%1$s', 'PSH-ORG', 'Push Org');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%2$s', '%1$s', 'PSH-A', 'Push Company', 'America/Lima');
                INSERT INTO tms.company_settings (company_id, dispatch_confirmation_mode)
                    VALUES ('%2$s', 'EXTERNAL_REQUIRED');
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES
                    ('%3$s', 'psh.admin@example.invalid', 'Office Admin');
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%1$s', '%2$s' FROM tms.app_user WHERE email = 'psh.admin@example.invalid';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = 'psh.admin@example.invalid'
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
        carrierUser(CARRIER_A_AUTH, "chofer.psh.a@example.invalid", carrierA);
        carrierUser(CARRIER_A2_AUTH, "chofer.psh.a2@example.invalid", carrierA);
        carrierUser(CARRIER_B_AUTH, "chofer.psh.b@example.invalid", carrierB);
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
    @DisplayName("devices: registration is idempotent on the token and never echoes it; a shared phone moves to"
            + " the new user; logout is idempotent; another carrier sees and touches nothing")
    void deviceRegistration() throws Exception {
        String token = "fcm-token-" + UUID.randomUUID();
        String first = register(CARRIER_A_AUTH, token, "1.0.0").andExpect(status().isOk())
                .andExpect(jsonPath("$.platform").value("ANDROID"))
                .andExpect(jsonPath("$.appVersion").value("1.0.0"))
                .andReturn().getResponse().getContentAsString();
        assertThat(first).doesNotContain(token).doesNotContain("registrationToken");
        String deviceId = JsonPath.read(first, "$.id");

        // The app starts again, a new version: the same row.
        register(CARRIER_A_AUTH, token, "1.0.1").andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(deviceId))
                .andExpect(jsonPath("$.appVersion").value("1.0.1"));
        String hash = "encode(sha256(convert_to('" + token + "', 'UTF8')), 'hex')";
        assertThat(value("SELECT count(*) FROM tms.push_device WHERE token_hash = " + hash)).isEqualTo("1");

        // Bad requests and the office.
        asCarrier(CARRIER_A_AUTH, post(DEVICES).contentType(MediaType.APPLICATION_JSON)
                .content("{\"platform\":\"IOS\",\"registrationToken\":\"x\"}")).andExpect(status().isBadRequest());
        asCarrier(CARRIER_A_AUTH, post(DEVICES).contentType(MediaType.APPLICATION_JSON)
                .content("{\"platform\":\"ANDROID\",\"registrationToken\":\" \"}")).andExpect(status().isBadRequest());
        register(ADMIN_AUTH, "office-token", null).andExpect(status().isForbidden());

        // Carrier B: neither sees nor revokes A's phone; the same token is refused, not stolen.
        asCarrier(CARRIER_B_AUTH, delete(DEVICES + "/" + deviceId)).andExpect(status().isNotFound());
        register(CARRIER_B_AUTH, token, null).andExpect(status().isConflict());
        String sql = "SELECT count(*) FROM tms.push_device WHERE id = '" + deviceId + "'";
        assertThat(asRuntimeRole(carrierB, sql)).isEqualTo("0");
        assertThat(asRuntimeRole(carrierA, sql)).isEqualTo("1");
        assertThat(asRuntimeRole(null, sql)).isEqualTo("1");
        assertThat(rowsWrittenAsRuntimeRole(carrierB, "UPDATE tms.push_device SET revoked_at = now(),"
                + " revoke_reason = 'LOGOUT' WHERE id = '" + deviceId + "'")).isZero();
        assertThat(rowsWrittenAsRuntimeRole(carrierB, "INSERT INTO tms.push_device (company_id, app_user_id,"
                + " carrier_id, platform, registration_token, token_hash) SELECT '" + COMPANY + "', id, '" + carrierA
                + "', 'ANDROID', 'x', repeat('a', 64) FROM tms.app_user WHERE email = 'chofer.psh.b@example.invalid'"))
                .isEqualTo(-1);

        // The phone is handed to another driver of carrier A without a logout: the first registration ends.
        String second = JsonPath.read(register(CARRIER_A2_AUTH, token, "1.0.1").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.id");
        assertThat(second).isNotEqualTo(deviceId);
        assertThat(value("SELECT revoke_reason FROM tms.push_device WHERE id = '" + deviceId + "'"))
                .isEqualTo("REPLACED");

        // Logout, twice.
        asCarrier(CARRIER_A2_AUTH, delete(DEVICES + "/" + second)).andExpect(status().isNoContent());
        asCarrier(CARRIER_A2_AUTH, delete(DEVICES + "/" + second)).andExpect(status().isNoContent());
        assertThat(value("SELECT revoke_reason FROM tms.push_device WHERE id = '" + second + "'")).isEqualTo("LOGOUT");
        // Somebody else's device id, even of the same carrier: 404.
        asCarrier(CARRIER_A_AUTH, delete(DEVICES + "/" + second)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("push: the warehouse dispatch and an office chat message queue in the transaction, the worker"
            + " sends to the carrier's live phones, a dead token revokes its device, no phone is SKIPPED")
    void pushes() throws Exception {
        String live = "live-" + UUID.randomUUID();
        String dead = "dead-" + UUID.randomUUID();
        register(CARRIER_A_AUTH, live, "1.0.0").andExpect(status().isOk());
        String deadDevice = JsonPath.read(register(CARRIER_A2_AUTH, dead, "1.0.0").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.id");

        Shipment shipment = dispatchedShipment(carrierA);
        String trip = "'" + shipment.tripId + "'";
        assertThat(value("SELECT count(*) FROM tms.driver_push WHERE trip_id = " + trip
                + " AND event_type = 'TRIP_DISPATCHED' AND status = 'QUEUED'")).isEqualTo("1");

        // The driver writes: no push (the office has the bell). The office answers: one push.
        asCarrier(CARRIER_A_AUTH, multipart(PORTAL + "/" + shipment.tripId + "/messages").param("body", "Llegando")
                .header(ApiHeaders.IDEMPOTENCY_KEY, UUID.randomUUID().toString())).andExpect(status().isOk());
        asAdmin(multipart(TRIPS + "/" + shipment.tripId + "/messages").param("body", "Sí, en portería 2."))
                .andExpect(status().isOk());
        assertThat(value("SELECT count(*) FROM tms.driver_push WHERE trip_id = " + trip
                + " AND event_type = 'CHAT_MESSAGE'")).isEqualTo("1");
        assertThat(value("SELECT body FROM tms.driver_push WHERE trip_id = " + trip
                + " AND event_type = 'CHAT_MESSAGE'")).isEqualTo("Sí, en portería 2.");

        push.tokens.clear();
        push.messages.clear();
        dispatcher.dispatchDue();

        // Both pushes of this trip reached the live phone. The dead token was tried once - by whichever push
        // of the pass came first - and its device revoked, so the rest of the pass no longer targets it.
        assertThat(value("SELECT count(*) FROM tms.driver_push WHERE trip_id = " + trip + " AND status = 'SENT'"
                + " AND provider = 'STUB' AND devices_reached = 1 AND sent_at IS NOT NULL")).isEqualTo("2");
        assertThat(push.tokens).contains(live, dead);
        assertThat(push.tokens.stream().filter(dead::equals).count()).isEqualTo(1);
        assertThat(push.messages).anySatisfy(message -> {
            assertThat(message.data()).containsEntry("type", "CHAT_MESSAGE")
                    .containsEntry("tripId", shipment.tripId);
            assertThat(message.title()).contains(shipment.shipmentNumber);
        });
        assertThat(push.messages).anySatisfy(message ->
                assertThat(message.data()).containsEntry("type", "TRIP_DISPATCHED"));
        assertThat(value("SELECT revoke_reason FROM tms.push_device WHERE id = '" + deadDevice + "'"))
                .isEqualTo("UNREGISTERED");

        // A carrier with no phone: the push is kept, SKIPPED, and nothing is sent.
        Shipment other = dispatchedShipment(carrierB);
        push.tokens.clear();
        dispatcher.dispatchDue();
        assertThat(value("SELECT status || ':' || skip_reason FROM tms.driver_push WHERE trip_id = '" + other.tripId
                + "'")).isEqualTo("SKIPPED:NO_DEVICE");
        assertThat(push.tokens).isEmpty();

        // ADR-044 (V96): a carrier session may read and queue the pushes of its own visible trips - a driver
        // who starts a trip publishes the office's facts - and nothing of another carrier's.
        assertThat(asRuntimeRole(carrierA, "SELECT count(*) FROM tms.driver_push WHERE trip_id = " + trip))
                .isEqualTo("2");
        assertThat(asRuntimeRole(carrierB, "SELECT count(*) FROM tms.driver_push WHERE trip_id = " + trip))
                .isEqualTo("0");
        assertThat(rowsWrittenAsRuntimeRole(carrierB, "INSERT INTO tms.driver_push (company_id, carrier_id, trip_id,"
                + " event_type, title, body, dedupe_key, occurred_at) VALUES ('" + COMPANY + "', '" + carrierA + "', "
                + trip + ", 'CHAT_MESSAGE', 't', 'b', 'forged-" + UUID.randomUUID() + "', now())")).isEqualTo(-1);
        assertThat(rowsWrittenAsRuntimeRole(carrierA, "UPDATE tms.driver_push SET status = 'QUEUED' WHERE trip_id = "
                + trip)).isZero();
    }

    @Test
    @DisplayName("video: a delivery and an incident carry a video typed by its bytes; a fake video, an oversized"
            + " one or another carrier's trip store nothing; the office lists and downloads it")
    void video() throws Exception {
        Shipment shipment = dispatchedShipment(carrierA);
        String stopId = stopIdOf(shipment);
        stopAction(CARRIER_A_AUTH, shipment.tripId, stopId, "arrive").andExpect(status().isOk());

        // Declared video, bytes of a script: refused, and the delivery is not recorded either.
        delivery(shipment, stopId, "video/mp4", "#!/bin/sh".getBytes()).andExpect(status().isBadRequest());
        // Over the 64 KB limit of this test.
        delivery(shipment, stopId, "video/mp4", mp4(80_000)).andExpect(status().isBadRequest());
        assertThat(value("SELECT count(*) FROM tms.order_delivery WHERE order_id = '" + shipment.orderId + "'"))
                .isEqualTo("0");

        // An iPhone's QuickTime, declared as MP4: stored as what it is.
        byte[] mov = mp4(4096);
        mov[8] = 'q';
        mov[9] = 't';
        mov[10] = ' ';
        mov[11] = ' ';
        delivery(shipment, stopId, "video/mp4", mov).andExpect(status().isOk());
        assertThat(value("SELECT evidence_type || ':' || content_type || ':' || size_bytes FROM tms.delivery_evidence e"
                + " JOIN tms.order_delivery d ON d.id = e.order_delivery_id WHERE d.order_id = '" + shipment.orderId
                + "' AND e.evidence_type = 'VIDEO'")).isEqualTo("VIDEO:video/quicktime:4096");
        String deliveryId = value("SELECT id FROM tms.order_delivery WHERE order_id = '" + shipment.orderId + "'");
        String evidenceId = value("SELECT id FROM tms.delivery_evidence WHERE order_delivery_id = '" + deliveryId
                + "' AND evidence_type = 'VIDEO'");
        asAdmin(get(TRIPS + "/" + shipment.tripId + "/deliveries/" + deliveryId + "/evidence/" + evidenceId
                + "/content")).andExpect(status().isOk())
                .andExpect(content().contentType("video/quicktime"))
                .andExpect(content().bytes(mov));

        // An incident with a video.
        MockMultipartHttpServletRequestBuilder incident = multipart(PORTAL + "/" + shipment.tripId + "/incidents");
        incident.param("exceptionType", "VEHICLE_BREAKDOWN");
        incident.param("notes", "Llanta pinchada en la Panamericana");
        incident.file(new MockMultipartFile("video", "llanta.webm", "video/webm", webm()));
        incident.header(ApiHeaders.IDEMPOTENCY_KEY, UUID.randomUUID().toString());
        asCarrier(CARRIER_A_AUTH, incident).andExpect(status().isOk())
                .andExpect(jsonPath("$.incidents[?(@.exceptionType == 'VEHICLE_BREAKDOWN')].videoCount").value(1));
        String exceptionId = value("SELECT id FROM tms.trip_exception WHERE trip_id = '" + shipment.tripId
                + "' AND exception_type = 'VEHICLE_BREAKDOWN'");
        String list = asAdmin(get(TRIPS + "/" + shipment.tripId + "/exceptions/" + exceptionId + "/evidence"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].contentType").value("video/webm"))
                .andExpect(jsonPath("$[0].storageKey").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String videoId = JsonPath.read(list, "$[0].id");
        asAdmin(get(TRIPS + "/" + shipment.tripId + "/exceptions/" + exceptionId + "/evidence/" + videoId + "/content"))
                .andExpect(status().isOk()).andExpect(content().bytes(webm()));
        asAdmin(get(TRIPS + "/" + shipment.tripId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.exceptions[0].videoCount").value(1));

        // Carrier B: one 404, nothing written; and the office's list is closed to carriers.
        MockMultipartHttpServletRequestBuilder intruder = multipart(PORTAL + "/" + shipment.tripId + "/incidents");
        intruder.param("exceptionType", "OTHER");
        intruder.param("notes", "intruso");
        intruder.file(new MockMultipartFile("video", "x.webm", "video/webm", webm()));
        intruder.header(ApiHeaders.IDEMPOTENCY_KEY, UUID.randomUUID().toString());
        asCarrier(CARRIER_B_AUTH, intruder).andExpect(status().isNotFound());
        asCarrier(CARRIER_A_AUTH, get(TRIPS + "/" + shipment.tripId + "/exceptions/" + exceptionId + "/evidence"))
                .andExpect(status().isForbidden());
        String evidenceSql = "SELECT count(*) FROM tms.trip_exception_evidence WHERE trip_exception_id = '"
                + exceptionId + "'";
        assertThat(asRuntimeRole(carrierB, evidenceSql)).isEqualTo("0");
        assertThat(asRuntimeRole(carrierA, evidenceSql)).isEqualTo("1");
    }

    // -----------------------------------------------------------------------------------------

    private record Shipment(String tripId, String orderId, String shipmentNumber, String orderReference,
            String plate) {
    }

    static byte[] mp4(int size) {
        byte[] bytes = new byte[size];
        byte[] head = {0, 0, 0, 0x20, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm', 0, 0, 2, 0};
        System.arraycopy(head, 0, bytes, 0, head.length);
        return bytes;
    }

    static byte[] webm() {
        byte[] bytes = new byte[2048];
        byte[] head = {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, (byte) 0x9F, 0x42, (byte) 0x86, (byte) 0x81, 0x01,
                0x42, (byte) 0x82, (byte) 0x84, 'w', 'e', 'b', 'm'};
        System.arraycopy(head, 0, bytes, 0, head.length);
        return bytes;
    }

    private ResultActions register(UUID auth, String token, String appVersion) throws Exception {
        return asCarrier(auth, post(DEVICES).contentType(MediaType.APPLICATION_JSON)
                .content("{\"platform\":\"ANDROID\",\"registrationToken\":\"" + token + "\",\"appVersion\":"
                        + (appVersion == null ? "null" : "\"" + appVersion + "\"") + "}"));
    }

    private ResultActions delivery(Shipment shipment, String stopId, String videoType, byte[] video) throws Exception {
        MockMultipartHttpServletRequestBuilder request = multipart(PORTAL + "/" + shipment.tripId + "/stops/" + stopId
                + "/orders/" + shipment.orderId + "/delivery");
        request.param("result", "DELIVERED");
        request.param("receiverName", "M. Quispe");
        request.file(new MockMultipartFile("video", "entrega.mp4", videoType, video));
        request.header(ApiHeaders.IDEMPOTENCY_KEY, UUID.randomUUID().toString());
        return asCarrier(CARRIER_A_AUTH, request);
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
        String carrierCode = carrier.equals(carrierA) ? "TRSA" : "TRSB";
        String reference = "SLS-PSH-" + SEQUENCE.incrementAndGet();
        String body = """
                {"sourceSystem":"EWM_EBIM","dispatchReference":"%s","revision":1,"transportReference":"%s",
                 "loadReference":"CRG-%s","warehouseCode":"CD01","actualDispatchAt":"%s",
                 "carrier":{"code":"%s","name":"Transportes"},"vehicle":{"licensePlate":"%s","type":"FURGON"},
                 "totals":{"handlingUnits":2,"weightKg":1000},
                 "orders":[{"externalSource":"SAPB1_PE","externalReference":"%s","warehouseOrderNumber":"ORR-1",
                   "status":"SHIPPED","handlingUnits":2,"weightKg":1000,
                   "lines":[{"lineNumber":1,"materialCode":"SKU-100","quantity":100,"uom":"UN","handlingUnitCode":"HU-1"}]}],
                 "document":{"format":"SLS","version":"LOGFIRE-1","contentType":"text/plain","content":"[H1]|CD01"}}
                """.formatted(reference, shipment.shipmentNumber, reference, OffsetDateTime.now(), carrierCode,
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
                + " customer_name, external_source, external_reference) VALUES ('" + COMPANY + "', 'TO-PSH-"
                + String.format(Locale.ROOT, "%06d", number) + "', '" + origin + "', '" + destination + "', '"
                + serviceDate + "', 'READY_FOR_PLANNING', 1000, 10, 10, 'Cliente Uno SAC', 'SAPB1_PE', 'PED-PSH-"
                + number + "')");
        execute("INSERT INTO tms.transport_order_line (order_id, line_number, material_code, material_description,"
                + " quantity, uom) VALUES ('" + id + "', 1, 'SKU-100', 'Cemento', 100, 'UN')");
        return id;
    }

    private static String vehicle(String carrier) {
        int number = SEQUENCE.incrementAndGet();
        String type = insertReturningId("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg,"
                + " max_volume_m3, max_pallets) VALUES ('" + COMPANY + "', 'PSH-TYPE-" + number
                + "', 'Type', 100000, 400, 1000)");
        return insertReturningId("INSERT INTO tms.vehicle (company_id, code, license_plate, carrier_id,"
                + " vehicle_type_id) VALUES ('" + COMPANY + "', 'PSH-VEH-" + number + "', '"
                + String.format(Locale.ROOT, "P%02d-%03d", number % 100, number) + "', '" + carrier + "', '" + type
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
