package com.ebim.tms.orders.api;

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
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.UUID;
import org.hamcrest.Matchers;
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
 * «Reprogramar» and «Reeditar» end to end on PostgreSQL (migration V95, ADR-043): through the API, with
 * the planning side (trip release, SHIPMENT_CHANGED), the delivery line results (V75) and cash on delivery
 * (V93) real.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(OrderRescheduleAndRedeliveryIntegrationTest.JwtDecoderOverride.class)
class OrderRescheduleAndRedeliveryIntegrationTest {

    private static final String PLANNING = "/api/v1/planning";
    private static final String TRIPS = PLANNING + "/trips";
    private static final String ORDERS = "/api/v1/orders";
    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    private static final UUID ORGANIZATION = UUID.fromString("95959595-0000-4000-8000-000000000001");
    private static final UUID COMPANY = UUID.fromString("95959595-0000-4000-8000-0000000000c1");
    private static final UUID ADMIN_AUTH = UUID.fromString("95959595-0000-4000-8000-0000000000e1");

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private static String jdbcUrl;
    private static String origin;
    private static String destination;
    private static String otherDestination;
    private static String carrier;

    @Autowired
    private MockMvc mockMvc;

    private String adminToken;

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
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_reschedule_redelivery");
        seedFixture();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    private static void seedFixture() {
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%s', 'RSR-ORG', 'Reschedule Organization');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%s', '%s', 'RSR-A', 'Reschedule Company', 'America/Lima');
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES
                    ('%s', 'rsr.admin@example.invalid', 'RSR Admin');
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%s', '%s' FROM tms.app_user WHERE email = 'rsr.admin@example.invalid';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = 'rsr.admin@example.invalid'
                JOIN tms.role r ON r.code = 'COMPANY_ADMIN'
                WHERE m.company_id = '%s';
                """.formatted(ORGANIZATION, COMPANY, ORGANIZATION, ADMIN_AUTH, ORGANIZATION, COMPANY, COMPANY));
        origin = insertLocation("RSR-ORIGIN", "ORIGIN");
        destination = insertLocation("RSR-DEST", "DESTINATION");
        otherDestination = insertLocation("RSR-DEST-2", "DESTINATION");
        carrier = insertReturningId("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type,"
                + " tax_id_value) VALUES ('" + COMPANY + "', 'RSR-CARR', 'Reschedule Carrier', 'RUC', '20100000017')");
    }

    @BeforeEach
    void mintToken() {
        adminToken = TestJwts.validFor(ADMIN_AUTH);
        execute("UPDATE tms.company_settings SET redelivery_mode = 'REOPEN' WHERE company_id = '" + COMPANY + "'");
    }

    // --- «Reprogramar» ---------------------------------------------------------------------

    @Test
    @DisplayName("reschedule from the pool: new date, same status, one history row, «Reprogramado (1)», audited")
    void rescheduleFromThePool() throws Exception {
        LocalDate date = nextDate();
        String order = poolOrder(date);
        LocalDate newDate = date.plusDays(2);

        reschedule(order, newDate, "CUSTOMER_REQUEST", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY_FOR_PLANNING"))
                .andExpect(jsonPath("$.serviceDate").value(newDate.toString()))
                .andExpect(jsonPath("$.attempts.rescheduleCount").value(1))
                .andExpect(jsonPath("$.attempts.lastReschedule.fromServiceDate").value(date.toString()))
                .andExpect(jsonPath("$.attempts.lastReschedule.reasonCode").value("CUSTOMER_REQUEST"));

        assertThat(count("SELECT count(*) FROM tms.order_reschedule WHERE order_id = '" + order + "'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM tms.audit_event WHERE aggregate_id = '" + order
                + "' AND action = 'ORDER_RESCHEDULED'")).isEqualTo(1);

        mockMvc.perform(asAdmin(get(ORDERS + "/" + order + "/reschedules")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].toServiceDate").value(newDate.toString()))
                .andExpect(jsonPath("$[0].releasedTripId").value(Matchers.nullValue()));

        // The board filter: only rescheduled orders.
        String number = queryString("SELECT order_number FROM tms.transport_order WHERE id = '" + order + "'");
        mockMvc.perform(asAdmin(get(ORDERS + "/scheduling")).param("rescheduled", "true")
                        .param("orderNumber", number))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].orderId").value(order))
                .andExpect(jsonPath("$.content[0].attempts.rescheduleCount").value(1));
    }

    @Test
    @DisplayName("reschedule refuses a past date, the same date and OTHER without a note")
    void rescheduleValidation() throws Exception {
        LocalDate date = nextDate();
        String order = poolOrder(date);

        reschedule(order, LocalDate.now(LIMA).minusDays(1), "NO_STOCK", null).andExpect(status().isBadRequest());
        reschedule(order, date, "NO_STOCK", null).andExpect(status().isConflict());
        reschedule(order, date.plusDays(1), "OTHER", null).andExpect(status().isBadRequest());
        reschedule(order, date.plusDays(1), "OTHER", "Feriado regional").andExpect(status().isOk());
    }

    @Test
    @DisplayName("reschedule from a CONFIRMED trip: off the trip, stop removed, version bumped, SHIPMENT_CHANGED, back in the pool")
    void rescheduleFromAConfirmedTrip() throws Exception {
        LocalDate date = nextDate();
        String run = newRun(date);
        String trip = newTrip(run, date);
        String moving = poolOrder(date, destination);
        String staying = poolOrder(date, otherDestination);
        assign(trip, moving).andExpect(status().isOk());
        assign(trip, staying).andExpect(status().isOk());
        confirm(run).andExpect(status().isOk());
        assertThat(tripStatus(trip)).isEqualTo("CONFIRMED");
        assertThat(stopCount(trip)).isEqualTo(2);
        long versionBefore = versionOfTrip(trip);

        LocalDate newDate = date.plusDays(3);
        reschedule(moving, newDate, "NO_CAPACITY", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY_FOR_PLANNING"))
                .andExpect(jsonPath("$.serviceDate").value(newDate.toString()));

        assertThat(orderStatus(moving)).isEqualTo("READY_FOR_PLANNING");
        assertThat(new BigDecimal(queryString("SELECT allocated_pallets FROM tms.transport_order WHERE id = '"
                + moving + "'"))).isEqualByComparingTo("0");
        assertThat(count("SELECT count(*) FROM tms.trip_order_assignment WHERE order_id = '" + moving
                + "' AND status = 'ACTIVE'")).isZero();
        assertThat(stopCount(trip)).isEqualTo(1);
        assertThat(queryString("SELECT destination_id FROM tms.trip_stop WHERE trip_id = '" + trip + "'"))
                .isEqualTo(otherDestination);
        assertThat(versionOfTrip(trip)).isGreaterThan(versionBefore);
        assertThat(tripStatus(trip)).isEqualTo("CONFIRMED");
        assertThat(count("SELECT count(*) FROM tms.shipment_outbox_event WHERE trip_id = '" + trip
                + "' AND event_type = 'SHIPMENT_CHANGED'")).isEqualTo(1);
        assertThat(queryString("SELECT released_trip_id FROM tms.order_reschedule WHERE order_id = '" + moving + "'"))
                .isEqualTo(trip);
        assertThat(orderStatus(staying)).isEqualTo("PLANNED");

        // The last order of a confirmed trip does not leave it empty: cancelling the trip is the way out.
        reschedule(staying, newDate, "NO_CAPACITY", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(Matchers.containsString("Cancel the trip")));
        assertThat(orderStatus(staying)).isEqualTo("PLANNED");
    }

    @Test
    @DisplayName("reschedule is refused once the trip is IN_TRANSIT: record the delivery result instead")
    void rescheduleRefusedOnTheRoad() throws Exception {
        LocalDate date = nextDate();
        String run = newRun(date);
        String trip = newTrip(run, date);
        String order = poolOrder(date);
        assign(trip, order).andExpect(status().isOk());
        confirm(run).andExpect(status().isOk());
        transition(trip, "ready").andExpect(status().isOk());
        transition(trip, "dispatch").andExpect(status().isOk());

        reschedule(order, date.plusDays(1), "WEATHER_OR_ROAD", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(Matchers.containsString("record the delivery result")));
        assertThat(orderStatus(order)).isEqualTo("IN_EXECUTION");
        assertThat(queryString("SELECT service_date FROM tms.transport_order WHERE id = '" + order + "'"))
                .isEqualTo(date.toString());
        assertThat(count("SELECT count(*) FROM tms.order_reschedule WHERE order_id = '" + order + "'")).isZero();
    }

    @Test
    @DisplayName("bulk reschedule answers 207 with a result per order; each order is its own transaction")
    void bulkRescheduleReportsEachOrder() throws Exception {
        LocalDate date = nextDate();
        String good = poolOrder(date);
        String cancelled = poolOrder(date);
        execute("UPDATE tms.transport_order SET status = 'CANCELLED' WHERE id = '" + cancelled + "'");
        LocalDate newDate = date.plusDays(1);

        mockMvc.perform(asAdmin(post(ORDERS + "/reschedule"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderIds\":[\"" + good + "\",\"" + cancelled + "\"],\"serviceDate\":\"" + newDate
                                + "\",\"reasonCode\":\"CUSTOMER_ABSENT\"}"))
                .andExpect(status().isMultiStatus())
                .andExpect(jsonPath("$.submitted").value(2))
                .andExpect(jsonPath("$.rescheduled").value(1))
                .andExpect(jsonPath("$.refused").value(1))
                .andExpect(jsonPath("$.results[0].outcome").value("RESCHEDULED"))
                .andExpect(jsonPath("$.results[1].outcome").value("REFUSED"))
                .andExpect(jsonPath("$.results[1].message").value(Matchers.containsString("cancelled")));

        assertThat(queryString("SELECT service_date FROM tms.transport_order WHERE id = '" + good + "'"))
                .isEqualTo(newDate.toString());
    }

    // --- «Reeditar» ----------------------------------------------------------------------

    @Test
    @DisplayName("redelivery of a full failure: -R1 with every line, released on the new date; reopen then refused")
    void redeliveryOfAFullFailure() throws Exception {
        LocalDate date = nextDate();
        Created order = lineOrder(date);
        String trip = runOrderThroughATrip(order.id(), date, "{\"result\":\"REJECTED\",\"receiverName\":\"R. Q.\",\"notes\":\"Cliente ausente\"}");
        assertThat(orderStatus(order.id())).isEqualTo("DELIVERY_FAILED");

        LocalDate newDate = LocalDate.now(LIMA).plusDays(5);
        mockMvc.perform(asAdmin(get(ORDERS + "/" + order.id() + "/redelivery-preview")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allowed").value(true))
                .andExpect(jsonPath("$.nextOrderNumber").value(order.number() + "-R1"))
                .andExpect(jsonPath("$.linesSource").value("FULL_ORDER"));

        String body = redeliver(order.id(), newDate, "CUSTOMER_ABSENT")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderNumber").value(order.number() + "-R1"))
                .andExpect(jsonPath("$.status").value("READY_FOR_PLANNING"))
                .andExpect(jsonPath("$.serviceDate").value(newDate.toString()))
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[0].quantity").value(10))
                .andExpect(jsonPath("$.lines[1].quantity").value(20))
                .andExpect(jsonPath("$.totalWeightKg").value(90))
                .andExpect(jsonPath("$.attempts.redeliveryOf.orderNumber").value(order.number()))
                .andExpect(jsonPath("$.attempts.redeliveryAttempt").value(1))
                .andReturn().getResponse().getContentAsString();
        String child = JsonPath.read(body, "$.id");

        assertThat(orderStatus(order.id())).isEqualTo("DELIVERY_FAILED");
        mockMvc.perform(asAdmin(get(ORDERS + "/" + order.id())))
                .andExpect(jsonPath("$.attempts.redeliveredBy.orderNumber").value(order.number() + "-R1"));
        assertThat(count("SELECT count(*) FROM tms.audit_event WHERE action = 'ORDER_REDELIVERY_CREATED'"
                + " AND aggregate_id IN ('" + order.id() + "', '" + child + "')")).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM tms.business_outbox_event WHERE resource_id = '" + child
                + "' AND event_type = 'ORDER_REDELIVERY_CREATED'")).isEqualTo(1);

        // A child exists: neither reopen nor a second redelivery.
        mockMvc.perform(asAdmin(post(ORDERS + "/" + order.id() + "/reopen")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(Matchers.containsString("-R1")));
        redeliver(order.id(), newDate, "CUSTOMER_ABSENT").andExpect(status().isConflict());
        assertThat(trip).isNotNull();
    }

    @Test
    @DisplayName("redelivery of a partial with per-product quantities carries only what is still owed")
    void redeliveryOfAPartialWithQuantities() throws Exception {
        LocalDate date = nextDate();
        Created order = lineOrder(date);
        runOrderThroughATrip(order.id(), date, "{\"result\":\"PARTIAL\",\"notes\":\"Faltante\",\"deliveredAt\":\"@NOW@\"" + ",\"refusedLines\":[{\"orderLineId\":\"" + order.lineIds().get(0) + "\",\"quantity\":4}]}");
        assertThat(orderStatus(order.id())).isEqualTo("PARTIALLY_DELIVERED");

        mockMvc.perform(asAdmin(get(ORDERS + "/" + order.id() + "/redelivery-preview")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linesSource").value("DELIVERY_LINES"))
                .andExpect(jsonPath("$.lines[0].pending").value(4))
                .andExpect(jsonPath("$.lines[1].pending").value(0));

        redeliver(order.id(), LocalDate.now(LIMA).plusDays(3), "CUSTOMER_REQUEST")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines.length()").value(1))
                .andExpect(jsonPath("$.lines[0].materialCode").value("MAT-A"))
                .andExpect(jsonPath("$.lines[0].quantity").value(4))
                .andExpect(jsonPath("$.totalWeightKg").value(20))
                .andExpect(jsonPath("$.totalPallets").value(0.4));
    }

    @Test
    @DisplayName("a partial recorded without per-product quantities is refused: record them first")
    void redeliveryOfAPartialWithoutQuantitiesIsRefused() throws Exception {
        LocalDate date = nextDate();
        Created order = lineOrder(date);
        runOrderThroughATrip(order.id(), date, "{\"result\":\"PARTIAL\",\"notes\":\"Faltante\",\"deliveredAt\":\"@NOW@\"" + ",\"quantities\":{\"attemptedWeightKg\":90,\"attemptedVolumeM3\":3,\"attemptedPallets\":3,"
                + "\"deliveredWeightKg\":50,\"deliveredVolumeM3\":2,\"deliveredPallets\":2,"
                + "\"refusedWeightKg\":40,\"refusedVolumeM3\":1,\"refusedPallets\":1}}");
        assertThat(orderStatus(order.id())).isEqualTo("PARTIALLY_DELIVERED");

        mockMvc.perform(asAdmin(get(ORDERS + "/" + order.id() + "/redelivery-preview")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allowed").value(false))
                .andExpect(jsonPath("$.refusal").value(Matchers.containsString("Record the delivered quantity")));
        redeliver(order.id(), LocalDate.now(LIMA).plusDays(3), "CUSTOMER_REQUEST")
                .andExpect(status().isConflict());
        assertThat(count("SELECT count(*) FROM tms.transport_order WHERE redelivery_of_order_id = '" + order.id()
                + "'")).isZero();
    }

    @Test
    @DisplayName("cash on delivery: the redelivery asks only for the unpaid balance")
    void redeliveryCarriesTheCashBalance() throws Exception {
        LocalDate date = nextDate();
        Created order = lineOrder(date);
        mockMvc.perform(asAdmin(put(ORDERS + "/" + order.id() + "/cash-on-delivery"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"PEN\",\"amount\":100,\"acceptedMethods\":[\"CASH\",\"TRANSFER\"]}"))
                .andExpect(status().isOk());

        String run = newRun(date);
        String trip = newTrip(run, date);
        assign(trip, order.id()).andExpect(status().isOk());
        confirm(run).andExpect(status().isOk());
        transition(trip, "ready").andExpect(status().isOk());
        transition(trip, "dispatch").andExpect(status().isOk());
        String stop = stopIdsOf(trip).get(0);
        recordAtStop(trip, stop, order.id(), "{\"result\":\"PARTIAL\",\"notes\":\"Faltante\",\"deliveredAt\":\"@NOW@\"" + ",\"refusedLines\":[{\"orderLineId\":\"" + order.lineIds().get(1) + "\",\"quantity\":5}]}");
        mockMvc.perform(asAdmin(post("/api/v1/cash-on-delivery/trips/" + trip + "/stops/" + stop + "/orders/"
                        + order.id() + "/collections"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"method\":\"CASH\",\"amount\":30,\"currency\":\"PEN\"}"))
                .andExpect(status().isOk());
        transition(trip, "complete").andExpect(status().isOk());
        assertThat(orderStatus(order.id())).isEqualTo("PARTIALLY_DELIVERED");

        mockMvc.perform(asAdmin(get(ORDERS + "/" + order.id() + "/redelivery-preview")))
                .andExpect(jsonPath("$.cashOnDelivery.covered").value(30))
                .andExpect(jsonPath("$.cashOnDelivery.balance").value(70));
        String child = JsonPath.read(redeliver(order.id(), LocalDate.now(LIMA).plusDays(2), "CUSTOMER_ABSENT")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");

        assertThat(new BigDecimal(queryString("SELECT amount FROM tms.order_cash_on_delivery WHERE order_id = '"
                + child + "'"))).isEqualByComparingTo("70");
        assertThat(queryString("SELECT currency FROM tms.order_cash_on_delivery WHERE order_id = '" + child + "'"))
                .isEqualTo("PEN");
    }

    @Test
    @DisplayName("V98: a FAILED delivery is collected only with the switch on; the -R1 then carries only the balance,"
            + " and the payment is flagged once the switch is off again")
    void failedDeliveryCollectionReducesTheRedeliveryBalance() throws Exception {
        LocalDate date = nextDate();
        Created order = lineOrder(date);
        mockMvc.perform(asAdmin(put(ORDERS + "/" + order.id() + "/cash-on-delivery"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"PEN\",\"amount\":100,\"acceptedMethods\":[\"CASH\",\"TRANSFER\"]}"))
                .andExpect(status().isOk());
        String run = newRun(date);
        String trip = newTrip(run, date);
        assign(trip, order.id()).andExpect(status().isOk());
        confirm(run).andExpect(status().isOk());
        transition(trip, "ready").andExpect(status().isOk());
        transition(trip, "dispatch").andExpect(status().isOk());
        String stop = stopIdsOf(trip).get(0);
        recordAtStop(trip, stop, order.id(), "{\"result\":\"FAILED\",\"notes\":\"Rechazó la mercadería\"}");
        String collections = "/api/v1/cash-on-delivery/trips/" + trip + "/stops/" + stop + "/orders/" + order.id()
                + "/collections";

        // Off (the default): nothing is collected on a failed delivery.
        mockMvc.perform(asAdmin(post(collections)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"method\":\"CASH\",\"amount\":40}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(Matchers.containsString("cod-feature-disabled")));

        codSettings(true).andExpect(status().isOk()).andExpect(jsonPath("$.collectOnFailedDelivery").value(true));
        try {
            mockMvc.perform(asAdmin(post(collections)).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"method\":\"CASH\",\"amount\":40}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.orders[0].collections[0].flagged").value(false));
            // The ceiling still holds.
            mockMvc.perform(asAdmin(post(collections)).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"method\":\"TRANSFER\",\"amount\":60.01}"))
                    .andExpect(status().isConflict());
            transition(trip, "complete").andExpect(status().isOk());
            assertThat(orderStatus(order.id())).isEqualTo("DELIVERY_FAILED");

            mockMvc.perform(asAdmin(put("/api/v1/admin/companies/current/order-redelivery"))
                            .contentType(MediaType.APPLICATION_JSON).content("{\"redeliveryMode\":\"REDELIVERY_ORDER\"}"))
                    .andExpect(status().isOk());
            mockMvc.perform(asAdmin(get(ORDERS + "/" + order.id() + "/redelivery-preview")))
                    .andExpect(jsonPath("$.cashOnDelivery.covered").value(40))
                    .andExpect(jsonPath("$.cashOnDelivery.balance").value(60));
            String child = JsonPath.read(redeliver(order.id(), LocalDate.now(LIMA).plusDays(2), "CUSTOMER_REQUEST")
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
            assertThat(new BigDecimal(queryString("SELECT amount FROM tms.order_cash_on_delivery WHERE order_id = '"
                    + child + "'"))).isEqualByComparingTo("60");
            // The failed trip owes what it took (40), counted once; the child carries the rest.
            mockMvc.perform(asAdmin(get("/api/v1/cash-on-delivery/trips/" + trip)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.orders[0].dueOnTrip").value(40))
                    .andExpect(jsonPath("$.orders[0].difference").value(0));
        } finally {
            codSettings(false).andExpect(status().isOk());
        }
        // E15: with the switch off again, the payment on a failed delivery is flagged for review.
        mockMvc.perform(asAdmin(get("/api/v1/cash-on-delivery/trips/" + trip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orders[0].collections[0].flagged").value(true))
                .andExpect(jsonPath("$.orders[0].flaggedCollections").value(1));
    }

    private ResultActions codSettings(boolean onFailedDelivery) throws Exception {
        return mockMvc.perform(asAdmin(put("/api/v1/admin/companies/current/cash-on-delivery-settings"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"collectOnFailedDelivery\":" + onFailedDelivery + ",\"collectWithoutDelivery\":false}"));
    }

    @Test
    @DisplayName("numbering: a redelivery of -R1 is <root>-R2, never -R1-R1")
    void numberingFollowsTheRoot() throws Exception {
        LocalDate date = nextDate();
        Created order = lineOrder(date);
        runOrderThroughATrip(order.id(), date, "{\"result\":\"REJECTED\",\"notes\":\"Cliente ausente\"}");
        LocalDate secondDate = LocalDate.now(LIMA).plusDays(60 + SEQUENCE.incrementAndGet());
        String first = JsonPath.read(redeliver(order.id(), secondDate, "CUSTOMER_ABSENT")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");

        runOrderThroughATrip(first, secondDate, "{\"result\":\"REJECTED\",\"notes\":\"Cliente ausente\"}");
        assertThat(orderStatus(first)).isEqualTo("DELIVERY_FAILED");

        redeliver(first, LocalDate.now(LIMA).plusDays(4), "ADDRESS_ISSUE")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderNumber").value(order.number() + "-R2"))
                .andExpect(jsonPath("$.attempts.redeliveryOf.orderNumber").value(order.number() + "-R1"))
                .andExpect(jsonPath("$.attempts.rootOrderId").value(order.id()))
                .andExpect(jsonPath("$.attempts.redeliveryAttempt").value(2));
    }

    @Test
    @DisplayName("in REDELIVERY_ORDER mode «Reabrir» is refused and «Reeditar» is the way")
    void reopenRefusedInRedeliveryOrderMode() throws Exception {
        mockMvc.perform(asAdmin(put("/api/v1/admin/companies/current/order-redelivery"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"redeliveryMode\":\"REDELIVERY_ORDER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.redeliveryMode").value("REDELIVERY_ORDER"));
        mockMvc.perform(asAdmin(get(ORDERS + "/redelivery-mode")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.redeliveryMode").value("REDELIVERY_ORDER"));

        LocalDate date = nextDate();
        Created order = lineOrder(date);
        runOrderThroughATrip(order.id(), date, "{\"result\":\"REJECTED\",\"notes\":\"Cliente ausente\"}");

        mockMvc.perform(asAdmin(post(ORDERS + "/" + order.id() + "/reopen")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(Matchers.containsString("Reeditar")));
        assertThat(orderStatus(order.id())).isEqualTo("DELIVERY_FAILED");
        redeliver(order.id(), LocalDate.now(LIMA).plusDays(1), "CUSTOMER_ABSENT").andExpect(status().isCreated());
    }

    // --- helpers -----------------------------------------------------------------------

    private record Created(String id, String number, List<String> lineIds) {
    }

    private ResultActions reschedule(String orderId, LocalDate date, String reason, String note) throws Exception {
        String noteJson = note == null ? "" : ",\"note\":\"" + note + "\"";
        return mockMvc.perform(asAdmin(post(ORDERS + "/" + orderId + "/reschedule"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"serviceDate\":\"" + date + "\",\"reasonCode\":\"" + reason + "\"" + noteJson + "}"));
    }

    private ResultActions redeliver(String orderId, LocalDate date, String reason) throws Exception {
        return mockMvc.perform(asAdmin(post(ORDERS + "/" + orderId + "/redelivery"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"serviceDate\":\"" + date + "\",\"reasonCode\":\"" + reason + "\"}"));
    }

    /** A released two-line order: 10 x MAT-A at 5 kg (1 pallet) and 20 x MAT-B at 2 kg (2 pallets). */
    private Created lineOrder(LocalDate date) throws Exception {
        String body = mockMvc.perform(asAdmin(post(ORDERS))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"originId\":\"" + origin + "\",\"destinationId\":\"" + destination
                                + "\",\"serviceDate\":\"" + date + "\",\"priority\":\"NORMAL\",\"customerName\":"
                                + "\"Bodega Rosita\",\"lines\":["
                                + "{\"materialCode\":\"MAT-A\",\"materialDescription\":\"Producto A\",\"quantity\":10,"
                                + "\"uom\":\"UN\",\"unitWeightKg\":5,\"unitVolumeM3\":0.1,\"palletQuantity\":1},"
                                + "{\"materialCode\":\"MAT-B\",\"materialDescription\":\"Producto B\",\"quantity\":20,"
                                + "\"uom\":\"UN\",\"unitWeightKg\":2,\"unitVolumeM3\":0.1,\"palletQuantity\":2}]}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.id");
        mockMvc.perform(asAdmin(post(ORDERS + "/" + id + "/mark-ready"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"overrideReason\":\"integration test\"}"))
                .andExpect(status().isOk());
        return new Created(id, JsonPath.read(body, "$.orderNumber"), JsonPath.read(body, "$.lines[*].id"));
    }

    /** Plans the order alone on a trip of its date, dispatches it, records {@code delivery} and completes it. */
    private String runOrderThroughATrip(String orderId, LocalDate date, String delivery) throws Exception {
        String run = newRun(date);
        String trip = newTrip(run, date);
        assign(trip, orderId).andExpect(status().isOk());
        confirm(run).andExpect(status().isOk());
        transition(trip, "ready").andExpect(status().isOk());
        transition(trip, "dispatch").andExpect(status().isOk());
        String stop = stopIdsOf(trip).get(0);
        recordAtStop(trip, stop, orderId, delivery);
        transition(trip, "complete").andExpect(status().isOk());
        return trip;
    }

    private void recordAtStop(String tripId, String stopId, String orderId, String delivery) throws Exception {
        mockMvc.perform(asAdmin(post(TRIPS + "/" + tripId + "/stops/" + stopId + "/arrive"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        mockMvc.perform(asAdmin(put(TRIPS + "/" + tripId + "/stops/" + stopId + "/orders/" + orderId + "/delivery"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(delivery.replace("@NOW@", OffsetDateTime.now().toString())))
                .andExpect(status().isOk());
        mockMvc.perform(asAdmin(post(TRIPS + "/" + tripId + "/stops/" + stopId + "/complete"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
    }

    private ResultActions transition(String tripId, String action) throws Exception {
        return mockMvc.perform(asAdmin(post(TRIPS + "/" + tripId + "/" + action))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":" + versionOfTrip(tripId) + "}"));
    }

    private List<String> stopIdsOf(String tripId) throws Exception {
        String body = mockMvc.perform(asAdmin(get(TRIPS + "/" + tripId)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.stops[*].id");
    }

    private long versionOfTrip(String tripId) throws Exception {
        String body = mockMvc.perform(asAdmin(get(TRIPS + "/" + tripId)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Number version = JsonPath.read(body, "$.trip.version");
        return version.longValue();
    }

    private ResultActions assign(String tripId, String orderId) throws Exception {
        return mockMvc.perform(asAdmin(post(TRIPS + "/" + tripId + "/assignments"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"" + orderId + "\"}"));
    }

    private ResultActions confirm(String runId) throws Exception {
        return mockMvc.perform(asAdmin(post(PLANNING + "/runs/" + runId + "/confirm"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}"));
    }

    private String newRun(LocalDate date) throws Exception {
        String response = mockMvc.perform(asAdmin(post(PLANNING + "/runs"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"originId\":\"" + origin + "\",\"planningDate\":\"" + date + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.run.id");
    }

    private String newTrip(String runId, LocalDate date) throws Exception {
        String departure = date.atTime(8, 0).atZone(LIMA).toOffsetDateTime().toString();
        String response = mockMvc.perform(asAdmin(post(PLANNING + "/runs/" + runId + "/trips"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleId\":\"" + vehicle() + "\",\"plannedDepartureAt\":\"" + departure
                                + "\",\"version\":0}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.trip.id");
    }

    private MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder builder) {
        return builder.header("Authorization", "Bearer " + adminToken)
                .header(ApiHeaders.COMPANY_ID, COMPANY.toString());
    }

    private static String orderStatus(String orderId) {
        return queryString("SELECT status FROM tms.transport_order WHERE id = '" + orderId + "'");
    }

    private static String tripStatus(String tripId) {
        return queryString("SELECT status FROM tms.trip WHERE id = '" + tripId + "'");
    }

    private static long stopCount(String tripId) {
        return count("SELECT count(*) FROM tms.trip_stop WHERE trip_id = '" + tripId + "'");
    }

    private static long count(String sql) {
        return Long.parseLong(queryString(sql));
    }

    /** Far enough ahead that every new date is in the future, and one date per test. */
    private static LocalDate nextDate() {
        return LocalDate.now(LIMA).plusDays(20L + 3L * SEQUENCE.incrementAndGet());
    }

    private static String poolOrder(LocalDate serviceDate) {
        return poolOrder(serviceDate, destination);
    }

    /** A released 100-pallet order without lines, like the split-execution fixtures. */
    private static String poolOrder(LocalDate serviceDate, String destinationId) {
        return insertReturningId("INSERT INTO tms.transport_order (company_id, order_number, origin_id,"
                + " destination_id, service_date, status, total_weight_kg, total_volume_m3, total_pallets) VALUES ('"
                + COMPANY + "', 'TO-RSR-" + String.format(Locale.ROOT, "%06d", SEQUENCE.incrementAndGet()) + "', '"
                + origin + "', '" + destinationId + "', '" + serviceDate + "', 'READY_FOR_PLANNING', 1000, 10, 100)");
    }

    private static String vehicle() {
        int number = SEQUENCE.incrementAndGet();
        String type = insertReturningId("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg,"
                + " max_volume_m3, max_pallets) VALUES ('" + COMPANY + "', 'RSR-TYPE-" + number
                + "', 'Reschedule type', 100000, 400, 1000)");
        return insertReturningId("INSERT INTO tms.vehicle (company_id, code, license_plate, carrier_id,"
                + " vehicle_type_id) VALUES ('" + COMPANY + "', 'RSR-VEH-" + number + "', '"
                + String.format(Locale.ROOT, "RSR-%05d", number) + "', '" + carrier + "', '" + type + "')");
    }

    private static String insertLocation(String code, String role) {
        String id = insertReturningId("INSERT INTO tms.location (company_id, code, name) VALUES ('" + COMPANY
                + "', '" + code + "', '" + code + "')");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + id + "', '" + role + "')");
        return id;
    }

    private static String insertReturningId(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl);
                var statement = connection.createStatement();
                var resultSet = statement.executeQuery(sql + " RETURNING id")) {
            resultSet.next();
            return resultSet.getString(1);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not seed a reschedule fixture", failed);
        }
    }

    private static String queryString(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl);
                var statement = connection.createStatement();
                var resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getString(1);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not read the reschedule fixture", failed);
        }
    }

    private static void execute(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl);
                var statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not seed the reschedule fixture", failed);
        }
    }
}
