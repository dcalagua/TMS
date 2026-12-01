package com.ebim.tms.planning.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.integration.domain.IntegrationSecrets;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.TestJwts;
import com.jayway.jsonpath.JsonPath;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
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
 * V93 end to end (ADR-041): an order's cash-on-delivery terms, the driver collecting at the door from the
 * portal (with the delivery, and on its own), idempotent replays, the collection rules, the carrier boundary
 * in the API and in RLS, the office's «Cobranza en ruta» report and export, the driver's cash hand-over with
 * four eyes (service and database), the driver scorecard over the same trip, and the customer's
 * «Constancia de entrega» PDF through the tracking link - minimised, with the amount paid.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(CashOnDeliveryIntegrationTest.JwtDecoderOverride.class)
class CashOnDeliveryIntegrationTest {

    private static final String PLANNING = "/api/v1/planning";
    private static final String TRIPS = PLANNING + "/trips";
    private static final String PORTAL = "/api/v1/portal/trips";
    private static final String COD = "/api/v1/cash-on-delivery";
    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    private static final UUID ORGANIZATION = UUID.fromString("93939393-0000-4000-8000-000000000001");
    private static final UUID COMPANY = UUID.fromString("93939393-0000-4000-8000-0000000000c1");
    private static final UUID ADMIN_AUTH = UUID.fromString("93939393-0000-4000-8000-0000000000e1");
    private static final UUID SECOND_ADMIN_AUTH = UUID.fromString("93939393-0000-4000-8000-0000000000e4");
    private static final UUID CARRIER_A_AUTH = UUID.fromString("93939393-0000-4000-8000-0000000000e2");
    private static final UUID CARRIER_B_AUTH = UUID.fromString("93939393-0000-4000-8000-0000000000e3");

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private static String jdbcUrl;
    private static String origin;
    private static String destination;
    private static String carrierA;
    private static String carrierB;
    private static String driver;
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
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_cash_on_delivery");
        seed();
        String root = Files.createTempDirectory("tms-cod-evidence").toAbsolutePath().toString();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
        registry.add("tms.storage.evidence.mode", () -> "LOCAL");
        registry.add("tms.storage.evidence.root", () -> root);
    }

    private static void seed() {
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%1$s', 'COD-ORG', 'Valle Norte Org');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%2$s', '%1$s', 'COD-A', 'Distribuidora Valle Norte', 'America/Lima');
                INSERT INTO tms.company_settings (company_id, dispatch_confirmation_mode, tracking_plate_display)
                    VALUES ('%2$s', 'EXTERNAL_REQUIRED', 'MASKED');
                """.formatted(ORGANIZATION, COMPANY));
        officeUser(ADMIN_AUTH, "cod.admin@example.invalid");
        officeUser(SECOND_ADMIN_AUTH, "cod.supervisora@example.invalid");
        origin = insertReturningId("INSERT INTO tms.location (company_id, code, name, external_system,"
                + " external_reference) VALUES ('" + COMPANY + "', 'CD-LIMA', 'CD Lima', 'EWM', 'CD01')");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + origin + "', 'ORIGIN')");
        destination = insertReturningId("INSERT INTO tms.location (company_id, code, name, latitude, longitude)"
                + " VALUES ('" + COMPANY + "', 'BODEGA-1', 'Bodega Doña Rosa', -12.050000, -77.040000)");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + destination + "', 'DESTINATION')");
        carrierA = insertReturningId("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type,"
                + " tax_id_value) VALUES ('" + COMPANY + "', 'TRSA', 'Transportes SA', 'RUC', '20100000019')");
        carrierB = insertReturningId("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type,"
                + " tax_id_value) VALUES ('" + COMPANY + "', 'TRSB', 'Transportes SB', 'RUC', '20100000027')");
        carrierUser(CARRIER_A_AUTH, "chofer.cod.a@example.invalid", carrierA);
        carrierUser(CARRIER_B_AUTH, "chofer.cod.b@example.invalid", carrierB);
        driver = insertReturningId("INSERT INTO tms.driver (company_id, code, first_name, last_name, document_type,"
                + " document_number, license_number, carrier_id) VALUES ('" + COMPANY + "', 'CH-01', 'Pedro',"
                + " 'Ramírez', 'DNI', '40404040', 'Q40404040', '" + carrierA + "')");
        warehouseToken = client("EWM", "integration.dispatch:write");
    }

    private static void officeUser(UUID auth, String email) {
        execute("""
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES ('%1$s', '%2$s', '%2$s');
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%3$s', '%4$s' FROM tms.app_user WHERE email = '%2$s';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = '%2$s'
                JOIN tms.role r ON r.code = 'COMPANY_ADMIN';
                """.formatted(auth, email, ORGANIZATION, COMPANY));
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
    @DisplayName("terms, collection at the door with the delivery and on its own, replay, rules, carrier"
            + " boundary, report, export, four-eyes hand-over, scorecard and the customer's PDF")
    void cashOnDeliveryEndToEnd() throws Exception {
        Shipment shipment = dispatchedShipment();
        String trip = shipment.tripId;
        String order = shipment.orderId;

        // --- terms: the office sets them; the ERP shape is validated the same way ----------------
        asAdmin(put("/api/v1/orders/" + order + "/cash-on-delivery").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"pen\",\"amount\":150.00,\"acceptedMethods\":[\"CASH\",\"YAPE_PLIN\",\"CREDIT\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("PEN"))
                .andExpect(jsonPath("$.amount").value(150.00))
                .andExpect(jsonPath("$.source").value("OFFICE"));
        asAdmin(put("/api/v1/orders/" + order + "/cash-on-delivery").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"PEN\",\"amount\":-1,\"acceptedMethods\":[\"CASH\"]}"))
                .andExpect(status().isBadRequest());
        asAdmin(put("/api/v1/orders/" + order + "/cash-on-delivery").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"PEN\",\"amount\":10,\"acceptedMethods\":[\"BITCOIN\"]}"))
                .andExpect(status().isBadRequest());

        // The driver sees what to collect.
        String stop = stopIdOf(trip);
        asCarrier(CARRIER_A_AUTH, get(PORTAL + "/" + trip)).andExpect(status().isOk())
                .andExpect(jsonPath("$.stops[0].orders[0].cashOnDelivery.amount").value(150.00))
                .andExpect(jsonPath("$.stops[0].orders[0].cashOnDelivery.remaining").value(150.00));

        // Nothing is collected before the goods are handed over.
        collect(CARRIER_A_AUTH, trip, stop, order, UUID.randomUUID().toString(), "CASH", "10", null)
                .andExpect(status().isConflict());

        // --- delivered and paid in cash, in one request (one offline entry) ----------------------
        stopAction(CARRIER_A_AUTH, trip, stop, "arrive").andExpect(status().isOk());
        String deliveryKey = UUID.randomUUID().toString();
        deliverAndCollect(deliveryKey, trip, stop, order).andExpect(status().isOk())
                .andExpect(jsonPath("$.stops[0].orders[0].cashOnDelivery.paid").value(100.00))
                .andExpect(jsonPath("$.stops[0].orders[0].cashOnDelivery.remaining").value(50.00))
                .andExpect(jsonPath("$.stops[0].orders[0].cashOnDelivery.collections[0].hasVoucher").value(true));
        // The offline queue resends it: same answer, nothing twice.
        deliverAndCollect(deliveryKey, trip, stop, order).andExpect(status().isOk());
        assertThat(value("SELECT count(*) FROM tms.cod_collection WHERE trip_id = '" + trip + "'")).isEqualTo("1");

        // --- the rest with Yape; the rules refuse what they must -------------------------------
        collect(CARRIER_A_AUTH, trip, stop, order, UUID.randomUUID().toString(), "CHECK", "10", null)
                .andExpect(status().isBadRequest());
        collect(CARRIER_A_AUTH, trip, stop, order, UUID.randomUUID().toString(), "CASH", "10", "USD")
                .andExpect(status().isBadRequest());
        collect(CARRIER_A_AUTH, trip, stop, order, UUID.randomUUID().toString(), "CASH", "10.123", null)
                .andExpect(status().isBadRequest());
        collect(CARRIER_A_AUTH, trip, stop, order, UUID.randomUUID().toString(), "YAPE_PLIN", "60", null)
                .andExpect(status().isConflict());
        String yapeKey = UUID.randomUUID().toString();
        collect(CARRIER_A_AUTH, trip, stop, order, yapeKey, "YAPE_PLIN", "50", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.stops[0].orders[0].cashOnDelivery.remaining").value(0.0));
        collect(CARRIER_A_AUTH, trip, stop, order, yapeKey, "YAPE_PLIN", "50", null).andExpect(status().isOk());
        // The same key for another action is a conflict, not a silent success.
        stopActionWithKey(CARRIER_A_AUTH, trip, stop, "complete", yapeKey).andExpect(status().isConflict());
        assertThat(value("SELECT count(*) FROM tms.cod_collection WHERE trip_id = '" + trip + "'")).isEqualTo("2");

        // --- the carrier boundary: API ---------------------------------------------------------
        collect(CARRIER_B_AUTH, trip, stop, order, UUID.randomUUID().toString(), "CASH", "1", null)
                .andExpect(status().isNotFound());
        asCarrier(CARRIER_B_AUTH, get(PORTAL + "/" + trip)).andExpect(status().isNotFound());
        // ...and the portal is not the office.
        asCarrier(CARRIER_A_AUTH, get(COD + "/trips/" + trip)).andExpect(status().isForbidden());

        // --- the carrier boundary: RLS as the runtime role ----------------------------------------
        String countCollections = "SELECT count(*) FROM tms.cod_collection WHERE trip_id = '" + trip + "'";
        assertThat(asRuntimeRole(carrierA, countCollections)).isEqualTo("2");
        assertThat(asRuntimeRole(carrierB, countCollections)).isEqualTo("0");
        assertThat(asRuntimeRole(carrierB, "SELECT count(*) FROM tms.order_cash_on_delivery WHERE order_id = '"
                + order + "'")).isEqualTo("0");
        assertThat(asRuntimeRole(carrierA, "SELECT count(*) FROM tms.order_cash_on_delivery WHERE order_id = '"
                + order + "'")).isEqualTo("1");
        assertThat(asRuntimeRole(null, countCollections)).isEqualTo("2");
        // A carrier writes no terms, no correction, no hand-over; nobody edits a collection.
        assertThat(rowsWrittenAsRuntimeRole(carrierA, "UPDATE tms.order_cash_on_delivery SET amount = 1"
                + " WHERE order_id = '" + order + "'")).isEqualTo(-1);
        assertThat(rowsWrittenAsRuntimeRole(carrierA, "UPDATE tms.cod_collection SET amount = 1 WHERE trip_id = '"
                + trip + "'")).isEqualTo(-1);
        assertThat(rowsWrittenAsRuntimeRole(null, "DELETE FROM tms.cod_collection WHERE trip_id = '" + trip + "'"))
                .isEqualTo(-1);
        assertThat(rowsWrittenAsRuntimeRole(carrierA, "INSERT INTO tms.cod_collection (company_id, trip_id,"
                + " trip_stop_id, order_id, kind, method, currency, amount, reason, collected_at, source,"
                + " recorded_by_app_user_id) SELECT company_id, trip_id, trip_stop_id, order_id, 'ADJUSTMENT', 'CASH',"
                + " 'PEN', -10, 'x', now(), 'OFFICE', recorded_by_app_user_id FROM tms.cod_collection WHERE trip_id = '"
                + trip + "' LIMIT 1")).isEqualTo(-1);
        assertThat(rowsWrittenAsRuntimeRole(carrierB, "INSERT INTO tms.cod_collection (company_id, trip_id,"
                + " trip_stop_id, order_id, kind, method, currency, amount, collected_at, source,"
                + " recorded_by_app_user_id) SELECT company_id, trip_id, trip_stop_id, order_id, 'COLLECTION', 'CASH',"
                + " 'PEN', 1, now(), 'CARRIER_PORTAL', recorded_by_app_user_id FROM tms.cod_collection WHERE"
                + " trip_id = '" + trip + "' LIMIT 1")).isLessThanOrEqualTo(0);

        // --- the office: report, detail, export ----------------------------------------------------
        LocalDate date = LocalDate.parse(value("SELECT planning_date FROM tms.trip WHERE id = '" + trip + "'"));
        asAdmin(get(COD).param("from", date.toString()).param("to", date.toString())).andExpect(status().isOk())
                .andExpect(jsonPath("$.trips[0].tripId").value(trip))
                .andExpect(jsonPath("$.trips[0].due").value(150.00))
                .andExpect(jsonPath("$.trips[0].paid").value(150.00))
                .andExpect(jsonPath("$.trips[0].difference").value(0.0))
                .andExpect(jsonPath("$.trips[0].toHandIn").value(100.00))
                .andExpect(jsonPath("$.trips[0].collected.cash").value(100.00))
                .andExpect(jsonPath("$.trips[0].collected.yapePlin").value(50.00))
                .andExpect(jsonPath("$.trips[0].driverName").value("Ramírez, Pedro"))
                .andExpect(jsonPath("$.totals[0].currency").value("PEN"));
        String export = asAdmin(get(COD + "/export").param("from", date.toString()).param("to", date.toString()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")))
                .andReturn().getResponse().getContentAsString();
        assertThat(export).contains("orderNumber").contains(shipment.orderNumber).contains("150.00");
        String detail = asAdmin(get(COD + "/trips/" + trip)).andExpect(status().isOk())
                .andExpect(jsonPath("$.orders[0].paid").value(150.00))
                .andExpect(jsonPath("$.handIn[0].expectedNow").value(100.00))
                .andReturn().getResponse().getContentAsString();
        String voucherCollection = JsonPath.read(detail, "$.orders[0].collections[0].id");
        asAdmin(get(COD + "/trips/" + trip + "/collections/" + voucherCollection + "/voucher"))
                .andExpect(status().isOk());

        // --- the hand-over: four eyes --------------------------------------------------------
        asAdmin(post(COD + "/trips/" + trip + "/handovers").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"PEN\",\"handedAmount\":90}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.handIn[0].live.status").value("PENDING"))
                .andExpect(jsonPath("$.handIn[0].live.difference").value(-10.00))
                .andExpect(jsonPath("$.handIn[0].live.recordedByMe").value(true));
        asAdmin(post(COD + "/trips/" + trip + "/handovers").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"PEN\",\"handedAmount\":100}"))
                .andExpect(status().isConflict());
        String handover = value("SELECT id FROM tms.cod_handover WHERE trip_id = '" + trip + "'");
        asAdmin(post(COD + "/handovers/" + handover + "/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict());
        // The database holds the same rule.
        assertThat(sqlStateOf("UPDATE tms.cod_handover SET status = 'CONFIRMED', confirmed_by_app_user_id ="
                + " recorded_by_app_user_id, confirmed_at = now() WHERE id = '" + handover + "'")).isEqualTo("23514");
        asUser(SECOND_ADMIN_AUTH, post(COD + "/handovers/" + handover + "/confirm")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.handIn[0].live.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.handIn[0].live.recordedByMe").value(false));
        assertThat(value("SELECT count(*) FROM tms.audit_event WHERE action IN ('COD_COLLECTED',"
                + " 'COD_HANDOVER_RECORDED', 'COD_HANDOVER_CONFIRMED', 'COD_EXPECTATION_SET')")).isEqualTo("5");

        // --- the driver scorecard over the same trip ------------------------------------------------
        asAdmin(get("/api/v1/reporting/driver-scorecard").param("from", date.toString()).param("to", date.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.codVisible").value(true))
                .andExpect(jsonPath("$.drivers[0].driverName").value("Ramírez, Pedro"))
                .andExpect(jsonPath("$.drivers[0].delivered").value(1))
                .andExpect(jsonPath("$.drivers[0].podHandovers").value(1))
                .andExpect(jsonPath("$.drivers[0].cod[0].difference").value(0.0))
                .andExpect(jsonPath("$.drivers[0].rank").value(1));
        asAdmin(get("/api/v1/reporting/driver-scorecard/trips").param("driverId", driver)
                        .param("from", date.toString()).param("to", date.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trips[0].tripId").value(trip));

        // --- the customer's «Constancia de entrega» through the tracking link -----------------------
        String issued = asAdmin(post("/api/v1/orders/" + order + "/tracking-links"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(issued, "$.token");
        byte[] pdf = mockMvc.perform(get("/api/v1/public/tracking/" + token + "/proof-of-delivery"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/pdf"))
                .andReturn().getResponse().getContentAsByteArray();
        String text;
        try (PDDocument document = Loader.loadPDF(pdf)) {
            text = new PDFTextStripper().getText(document);
        }
        assertThat(text).contains("Constancia de entrega").contains("Distribuidora Valle Norte")
                .contains("Bodega Doña Rosa").contains("María Q.").contains("Efectivo").contains("S/ 100.00")
                .contains("Yape/Plin").contains("S/ 50.00").contains("Transportes SA");
        assertThat(text).doesNotContain(order).doesNotContain(trip).doesNotContain(COMPANY.toString())
                .doesNotContain("Pedro").doesNotContain("Quispe").doesNotContain(shipment.plate)
                .doesNotContain(shipment.shipmentNumber);
        // An order not handed over has no receipt: the same 404 as a dead link.
        Shipment pending = dispatchedShipment();
        String pendingToken = JsonPath.read(asAdmin(post("/api/v1/orders/" + pending.orderId + "/tracking-links"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.token");
        mockMvc.perform(get("/api/v1/public/tracking/" + pendingToken + "/proof-of-delivery"))
                .andExpect(status().isNotFound());
    }

    // -----------------------------------------------------------------------------------------

    private record Shipment(String tripId, String orderId, String orderNumber, String shipmentNumber,
            String orderReference, String plate) {
    }

    private ResultActions deliverAndCollect(String key, String trip, String stop, String order) throws Exception {
        MockMultipartHttpServletRequestBuilder request =
                multipart(PORTAL + "/" + trip + "/stops/" + stop + "/orders/" + order + "/delivery");
        request.param("result", "DELIVERED");
        request.param("receiverName", "María Quispe Huamán");
        request.param("collectionMethod", "CASH");
        request.param("collectionAmount", "100");
        request.param("collectionReference", "REC-001");
        request.file(new MockMultipartFile("voucher", "voucher.png", "image/png", png()));
        request.file(new MockMultipartFile("photos", "entrega.png", "image/png", png()));
        request.header(ApiHeaders.IDEMPOTENCY_KEY, key);
        return asCarrier(CARRIER_A_AUTH, request);
    }

    private ResultActions collect(UUID auth, String trip, String stop, String order, String key, String method,
            String amount, String currency) throws Exception {
        MockMultipartHttpServletRequestBuilder request =
                multipart(PORTAL + "/" + trip + "/stops/" + stop + "/orders/" + order + "/collections");
        request.param("method", method);
        request.param("amount", amount);
        if (currency != null) {
            request.param("currency", currency);
        }
        request.header(ApiHeaders.IDEMPOTENCY_KEY, key);
        return asCarrier(auth, request);
    }

    private ResultActions stopAction(UUID auth, String tripId, String stopId, String action) throws Exception {
        return stopActionWithKey(auth, tripId, stopId, action, UUID.randomUUID().toString());
    }

    private ResultActions stopActionWithKey(UUID auth, String tripId, String stopId, String action, String key)
            throws Exception {
        return asCarrier(auth, post(PORTAL + "/" + tripId + "/stops/" + stopId + "/" + action)
                .header(ApiHeaders.IDEMPOTENCY_KEY, key)
                .contentType(MediaType.APPLICATION_JSON).content("{}"));
    }

    private String stopIdOf(String trip) throws Exception {
        String detail = asCarrier(CARRIER_A_AUTH, get(PORTAL + "/" + trip)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(detail, "$.stops[0].stopId");
    }

    private Shipment dispatchedShipment() throws Exception {
        LocalDate date = LocalDate.now(LIMA).minusDays(20).plusDays(SEQUENCE.incrementAndGet() % 10);
        String order = order(date);
        String run = newRun(date);
        String trip = newTrip(run, date);
        asAdmin(post(TRIPS + "/" + trip + "/assignments").contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"" + order + "\"}")).andExpect(status().isOk());
        asAdmin(post(PLANNING + "/runs/" + run + "/confirm").contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}")).andExpect(status().isOk());
        execute("UPDATE tms.trip SET driver_id = '" + driver + "' WHERE id = '" + trip + "'");
        Shipment shipment = new Shipment(trip, order,
                value("SELECT order_number FROM tms.transport_order WHERE id = '" + order + "'"),
                value("SELECT shipment_number FROM tms.trip WHERE id = '" + trip + "'"),
                value("SELECT external_reference FROM tms.transport_order WHERE id = '" + order + "'"),
                value("SELECT v.license_plate FROM tms.trip t JOIN tms.vehicle v ON v.id = t.vehicle_id WHERE t.id = '"
                        + trip + "'"));
        String reference = "SLS-COD-" + SEQUENCE.incrementAndGet();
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

    private String newTrip(String runId, LocalDate date) throws Exception {
        String departure = date.atTime(8, 0).atZone(LIMA).toOffsetDateTime().toString();
        String response = asAdmin(post(PLANNING + "/runs/" + runId + "/trips").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleId\":\"" + vehicle() + "\",\"plannedDepartureAt\":\"" + departure
                                + "\",\"version\":0}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.trip.id");
    }

    private ResultActions asAdmin(AbstractMockHttpServletRequestBuilder<?> builder) throws Exception {
        return asUser(ADMIN_AUTH, builder);
    }

    private ResultActions asCarrier(UUID auth, AbstractMockHttpServletRequestBuilder<?> builder) throws Exception {
        return asUser(auth, builder);
    }

    private ResultActions asUser(UUID auth, AbstractMockHttpServletRequestBuilder<?> builder) throws Exception {
        builder.header("Authorization", "Bearer " + TestJwts.validFor(auth));
        builder.header(ApiHeaders.COMPANY_ID, COMPANY.toString());
        return mockMvc.perform(builder);
    }

    private static byte[] png() throws IOException {
        BufferedImage image = new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.ORANGE);
        graphics.fillRect(0, 0, 40, 30);
        graphics.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static String order(LocalDate serviceDate) {
        int number = SEQUENCE.incrementAndGet();
        String id = insertReturningId("INSERT INTO tms.transport_order (company_id, order_number, origin_id,"
                + " destination_id, service_date, status, total_weight_kg, total_volume_m3, total_pallets,"
                + " customer_name, external_source, external_reference) VALUES ('" + COMPANY + "', 'PED-COD-"
                + String.format(Locale.ROOT, "%06d", number) + "', '" + origin + "', '" + destination + "', '"
                + serviceDate + "', 'READY_FOR_PLANNING', 1000, 10, 10, 'Bodega Doña Rosa', 'SAPB1_PE', 'PED-COD-REF-"
                + number + "')");
        execute("INSERT INTO tms.transport_order_line (order_id, line_number, material_code, material_description,"
                + " quantity, uom) VALUES ('" + id + "', 1, 'SKU-100', 'Gaseosa 500 ml', 100, 'UN')");
        return id;
    }

    private static String vehicle() {
        int number = SEQUENCE.incrementAndGet();
        String type = insertReturningId("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg,"
                + " max_volume_m3, max_pallets) VALUES ('" + COMPANY + "', 'COD-TYPE-" + number
                + "', 'Type', 100000, 400, 1000)");
        return insertReturningId("INSERT INTO tms.vehicle (company_id, code, license_plate, carrier_id,"
                + " vehicle_type_id) VALUES ('" + COMPANY + "', 'COD-VEH-" + number + "', '"
                + String.format(Locale.ROOT, "C%02d-%03d", number % 100, number) + "', '" + carrierA + "', '" + type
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

    /** Rows written, or -1 when the database refused the statement (privilege or policy). */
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

    private static String sqlStateOf(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl)) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                statement.executeUpdate(sql);
                return null;
            } catch (SQLException refused) {
                return refused.getSQLState();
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
