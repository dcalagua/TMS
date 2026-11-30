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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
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
 * ADR-037 end to end. A trip on the road is re-optimised from the truck's reported position: the
 * stop already served stays first, the pending ones are reordered, a stale version and a changed set
 * of pending stops are refused, the driver gets a chat message and the portal shows the new order
 * with the banner. An urgent order released for today is ranked against a confirmed trip and a trip
 * on the road, refused on the road without the goods on board, inserted with them (straight into
 * execution), and inserted into the confirmed trip with the warehouse told. Another tenant sees none
 * of it.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DynamicReplanningIntegrationTest.JwtDecoderOverride.class)
class DynamicReplanningIntegrationTest {

    private static final String PLANNING = "/api/v1/planning";
    private static final String TRIPS = PLANNING + "/trips";
    private static final String PORTAL = "/api/v1/portal/trips";
    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    private static final UUID ORGANIZATION = UUID.fromString("83838383-0000-4000-8000-000000000001");
    private static final UUID COMPANY = UUID.fromString("83838383-0000-4000-8000-0000000000c1");
    private static final UUID COMPANY_B = UUID.fromString("83838383-0000-4000-8000-0000000000c2");
    private static final UUID ADMIN_AUTH = UUID.fromString("83838383-0000-4000-8000-0000000000e1");
    private static final UUID CARRIER_AUTH = UUID.fromString("83838383-0000-4000-8000-0000000000e2");
    private static final UUID ADMIN_B_AUTH = UUID.fromString("83838383-0000-4000-8000-0000000000e3");

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private static String jdbcUrl;
    private static String origin;
    /** On a line south of the origin: near, middle, far. */
    private static String near;
    private static String middle;
    private static String far;
    private static String carrier;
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
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_dynamic_replanning");
        seed();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
        registry.add("tms.integration.webhooks.poll-interval", () -> "1h");
        registry.add("tms.planning.optimization.max-iterations", () -> "300");
        registry.add("tms.planning.optimization.max-iterations-without-improvement", () -> "100");
    }

    private static void seed() {
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%1$s', 'DYN-ORG', 'Dynamic Org');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%2$s', '%1$s', 'DYN-A', 'Dynamic Company', 'America/Lima'),
                    ('%4$s', '%1$s', 'DYN-B', 'Other Company', 'America/Lima');
                INSERT INTO tms.company_settings (company_id, dispatch_confirmation_mode)
                    VALUES ('%2$s', 'EXTERNAL_REQUIRED');
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES
                    ('%3$s', 'dyn.admin@example.invalid', 'Office Admin'),
                    ('%5$s', 'dyn.admin.b@example.invalid', 'Other Admin');
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%1$s', '%2$s' FROM tms.app_user WHERE email = 'dyn.admin@example.invalid';
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%1$s', '%4$s' FROM tms.app_user WHERE email = 'dyn.admin.b@example.invalid';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id
                    AND u.email IN ('dyn.admin@example.invalid', 'dyn.admin.b@example.invalid')
                JOIN tms.role r ON r.code = 'COMPANY_ADMIN';
                """.formatted(ORGANIZATION, COMPANY, ADMIN_AUTH, COMPANY_B, ADMIN_B_AUTH));
        origin = insertReturningId("INSERT INTO tms.location (company_id, code, name, external_system,"
                + " external_reference, latitude, longitude) VALUES ('" + COMPANY + "', 'CD-DYN', 'CD Dinámico', 'EWM',"
                + " 'CD01', -12.000000, -77.000000)");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + origin + "', 'ORIGIN')");
        near = destination("CERCA", "Cliente Cerca", "-12.050000");
        middle = destination("MEDIO", "Cliente Medio", "-12.120000");
        far = destination("LEJOS", "Cliente Lejos", "-12.200000");
        carrier = insertReturningId("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type,"
                + " tax_id_value) VALUES ('" + COMPANY + "', 'TRDY', 'Transportes Dinámicos', 'RUC', '20100000019')");
        execute("""
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES ('%1$s', 'chofer.dyn@example.invalid', 'Chofer');
                INSERT INTO tms.membership (app_user_id, organization_id, company_id, carrier_id)
                SELECT id, '%2$s', '%3$s', '%4$s' FROM tms.app_user WHERE email = 'chofer.dyn@example.invalid';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = 'chofer.dyn@example.invalid'
                JOIN tms.role r ON r.code = 'CARRIER_OPERATOR';
                """.formatted(CARRIER_AUTH, ORGANIZATION, COMPANY, carrier));
        warehouseToken = client("EWM", "integration.dispatch:write");
    }

    private static String destination(String code, String name, String latitude) {
        String id = insertReturningId("INSERT INTO tms.location (company_id, code, name, latitude, longitude)"
                + " VALUES ('" + COMPANY + "', '" + code + "', '" + name + "', " + latitude + ", -77.000000)");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + id + "', 'DESTINATION')");
        return id;
    }

    // -----------------------------------------------------------------------------------------

    @Test
    @DisplayName("on the road: pending stops reordered from the truck's position, version checked, driver told, portal follows")
    void reoptimisesATripOnTheRoad() throws Exception {
        LocalDate date = LocalDate.now(LIMA).minusDays(10 + SEQUENCE.incrementAndGet() % 20);
        // Assigned far, near, middle: the stops come out in that order, a zig-zag.
        List<String> orders = List.of(order(far, date), order(near, date), order(middle, date));
        String run = newRun(date);
        String trip = newTrip(run, date);
        for (String order : orders) {
            assign(trip, order);
        }
        confirm(run);
        dispatch(trip, orders);

        // The truck served the far stop first and is now on its way back north.
        String farStop = value("SELECT id FROM tms.trip_stop WHERE trip_id = '" + trip + "' AND destination_id = '"
                + far + "'");
        asAdmin(post(TRIPS + "/" + trip + "/stops/" + farStop + "/arrive").contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isOk());
        asAdmin(post(TRIPS + "/" + trip + "/stops/" + farStop + "/complete").contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isOk());
        String at = OffsetDateTime.now().minusMinutes(1).truncatedTo(ChronoUnit.SECONDS).toString();
        asCarrier(post(PORTAL + "/" + trip + "/positions").header(ApiHeaders.IDEMPOTENCY_KEY, UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"positions\":[{\"recordedAt\":\"" + at + "\",\"latitude\":-12.19,\"longitude\":-77.0}]}"))
                .andExpect(status().isOk());

        String proposal = asAdmin(post(TRIPS + "/" + trip + "/en-route-optimization")).andExpect(status().isOk())
                .andExpect(jsonPath("$.start.source").value("LIVE_POSITION"))
                .andExpect(jsonPath("$.fixedStops.length()").value(1))
                .andExpect(jsonPath("$.fixedStops[0].executionStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.pendingDestinationIds.length()").value(2))
                .andExpect(jsonPath("$.comparison.applicable").value(true))
                .andExpect(jsonPath("$.comparison.improved").value(true))
                .andExpect(jsonPath("$.comparison.proposed.destinationIds[0]").value(middle))
                .andExpect(jsonPath("$.comparison.proposed.destinationIds[1]").value(near))
                .andExpect(jsonPath("$.comparison.proposed.stops[0].sequence").value(2))
                .andReturn().getResponse().getContentAsString();
        int version = JsonPath.read(proposal, "$.comparison.tripVersion");
        String reordered = "{\"pendingDestinationIds\":[\"" + middle + "\",\"" + near + "\"],\"version\":";

        // Another tenant cannot see the trip at all.
        asOtherTenant(post(TRIPS + "/" + trip + "/en-route-optimization")).andExpect(status().isNotFound());
        asOtherTenant(post(TRIPS + "/" + trip + "/en-route-optimization/apply").contentType(MediaType.APPLICATION_JSON)
                .content(reordered + version + "}")).andExpect(status().isNotFound());
        // A stale version is refused.
        asAdmin(post(TRIPS + "/" + trip + "/en-route-optimization/apply").contentType(MediaType.APPLICATION_JSON)
                .content(reordered + (version - 1) + "}")).andExpect(status().isConflict());

        asAdmin(post(TRIPS + "/" + trip + "/en-route-optimization/apply").contentType(MediaType.APPLICATION_JSON)
                .content(reordered + version + "}")).andExpect(status().isOk());

        assertThat(value("SELECT string_agg(destination_id::text, ',' ORDER BY sequence) FROM tms.trip_stop WHERE"
                + " trip_id = '" + trip + "'")).isEqualTo(far + "," + middle + "," + near);
        assertThat(value("SELECT sequence_source FROM tms.trip WHERE id = '" + trip + "'")).isEqualTo("OPTIMIZED");
        assertThat(value("SELECT count(*) FROM tms.trip_stop WHERE trip_id = '" + trip
                + "' AND execution_status = 'PENDING' AND eta_arrival_at IS NOT NULL")).isEqualTo("2");
        assertThat(value("SELECT count(*) FROM tms.trip_message WHERE trip_id = '" + trip
                + "' AND author_side = 'OFFICE' AND body LIKE 'La oficina reordenó tus paradas pendientes%'"))
                .isEqualTo("1");
        assertThat(value("SELECT count(*) FROM tms.audit_event WHERE aggregate_id = '" + trip
                + "' AND action = 'UPDATE' AND metadata LIKE '%EN_ROUTE%'")).isEqualTo("1");
        // ADR-037: a trip on the road announces nothing to the warehouse.
        assertThat(value("SELECT count(*) FROM tms.shipment_outbox_event WHERE trip_id = '" + trip
                + "' AND event_type = 'SHIPMENT_CHANGED'")).isEqualTo("0");

        // The driver's portal: the stops in the new order, the banner, the message unread.
        asCarrier(get(PORTAL + "/" + trip)).andExpect(status().isOk())
                .andExpect(jsonPath("$.stops[0].destinationName").value("Cliente Lejos"))
                .andExpect(jsonPath("$.stops[1].destinationName").value("Cliente Medio"))
                .andExpect(jsonPath("$.stops[2].destinationName").value("Cliente Cerca"))
                .andExpect(jsonPath("$.routeChange.source").value("OPTIMIZED"));
        asCarrier(get(PORTAL + "/" + trip + "/messages")).andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));

        // The proposal is now stale twice over: its version, and - once a stop is reached - its pending set.
        String middleStop = value("SELECT id FROM tms.trip_stop WHERE trip_id = '" + trip + "' AND destination_id = '"
                + middle + "'");
        asAdmin(post(TRIPS + "/" + trip + "/stops/" + middleStop + "/arrive").contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isOk());
        int current = Integer.parseInt(value("SELECT version FROM tms.trip WHERE id = '" + trip + "'"));
        asAdmin(post(TRIPS + "/" + trip + "/en-route-optimization/apply").contentType(MediaType.APPLICATION_JSON)
                .content(reordered + current + "}")).andExpect(status().isConflict());
    }

    @Test
    @DisplayName("urgent order: ranked against today's trips, the road only with the goods on board, confirmed trips announce it")
    void insertsAnUrgentOrder() throws Exception {
        LocalDate today = LocalDate.now(LIMA);
        String toConfirmed = order(near, today);
        String toRoad = order(far, today);
        String run = newRun(today);
        String confirmedTrip = newTrip(run, today);
        String roadTrip = newTrip(run, today);
        assign(confirmedTrip, toConfirmed);
        assign(roadTrip, toRoad);
        confirm(run);
        dispatch(roadTrip, List.of(toRoad));

        String urgent = order(middle, today);
        String options = asAdmin(post(PLANNING + "/orders/" + urgent + "/insertion-options")).andExpect(status().isOk())
                .andExpect(jsonPath("$.eligible").value(true))
                .andExpect(jsonPath("$.tripsConsidered").value(2))
                .andExpect(jsonPath("$.options.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        String road = "$.options[?(@.tripId == '" + roadTrip + "')]";
        String confirmed = "$.options[?(@.tripId == '" + confirmedTrip + "')]";
        assertThat(JsonPath.<List<Boolean>>read(options, road + ".feasible")).containsExactly(true);
        assertThat(JsonPath.<List<Boolean>>read(options, road + ".requiresGoodsOnBoard")).containsExactly(true);
        assertThat(JsonPath.<List<Boolean>>read(options, confirmed + ".requiresGoodsOnBoard")).containsExactly(false);
        assertThat(JsonPath.<List<Object>>read(options, confirmed + ".addedKm")).doesNotContainNull();
        assertThat(JsonPath.<List<Object>>read(options, confirmed + ".newEtaArrivalAt")).doesNotContainNull();
        assertThat(JsonPath.<List<Object>>read(options, road + ".capacityUsedPercentAfter")).doesNotContainNull();
        int roadVersion = JsonPath.<List<Integer>>read(options, road + ".tripVersion").getFirst();
        int position = JsonPath.<List<Integer>>read(options, road + ".position").getFirst();

        // Another tenant cannot see the order.
        asOtherTenant(post(PLANNING + "/orders/" + urgent + "/insertion-options")).andExpect(status().isNotFound());

        String apply = PLANNING + "/orders/" + urgent + "/insertion-options/apply";
        // On the road, without the goods on board: refused. With a stale version: refused.
        asAdmin(post(apply).contentType(MediaType.APPLICATION_JSON).content("{\"tripId\":\"" + roadTrip
                + "\",\"version\":" + roadVersion + ",\"position\":" + position + "}")).andExpect(status().isConflict());
        asAdmin(post(apply).contentType(MediaType.APPLICATION_JSON).content("{\"tripId\":\"" + roadTrip
                + "\",\"version\":" + (roadVersion - 1) + ",\"position\":" + position + ",\"goodsOnBoard\":true}"))
                .andExpect(status().isConflict());
        assertThat(value("SELECT status FROM tms.transport_order WHERE id = '" + urgent + "'"))
                .isEqualTo("READY_FOR_PLANNING");

        asAdmin(post(apply).contentType(MediaType.APPLICATION_JSON).content("{\"tripId\":\"" + roadTrip
                + "\",\"version\":" + roadVersion + ",\"position\":" + position + ",\"goodsOnBoard\":true}"))
                .andExpect(status().isOk());
        assertThat(value("SELECT status FROM tms.transport_order WHERE id = '" + urgent + "'")).isEqualTo("IN_EXECUTION");
        assertThat(value("SELECT count(*) FROM tms.trip_order_assignment WHERE trip_id = '" + roadTrip
                + "' AND order_id = '" + urgent + "' AND status = 'ACTIVE'")).isEqualTo("1");
        assertThat(value("SELECT count(*) FROM tms.trip_message WHERE trip_id = '" + roadTrip
                + "' AND body LIKE 'La oficina agregó una parada urgente%'")).isEqualTo("1");
        assertThat(value("SELECT count(*) FROM tms.audit_event WHERE aggregate_id = '" + roadTrip
                + "' AND action = 'ASSIGN_ORDER' AND metadata LIKE '%goodsOnBoard%'")).isEqualTo("1");
        assertThat(value("SELECT count(*) FROM tms.shipment_outbox_event WHERE trip_id = '" + roadTrip
                + "' AND event_type = 'SHIPMENT_CHANGED'")).isEqualTo("0");
        String portal = asCarrier(get(PORTAL + "/" + roadTrip)).andExpect(status().isOk())
                .andExpect(jsonPath("$.stops.length()").value(2))
                .andExpect(jsonPath("$.routeChange").exists())
                .andReturn().getResponse().getContentAsString();
        List<String> portalOrders = JsonPath.read(portal, "$.stops[*].orders[*].orderId");
        assertThat(portalOrders).contains(urgent);

        // The same order cannot go twice; a second urgent order goes to the confirmed trip and the warehouse hears it.
        asAdmin(post(PLANNING + "/orders/" + urgent + "/insertion-options")).andExpect(status().isOk())
                .andExpect(jsonPath("$.eligible").value(false));
        String second = order(middle, today);
        String secondOptions = asAdmin(post(PLANNING + "/orders/" + second + "/insertion-options"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        int confirmedVersion = JsonPath.<List<Integer>>read(secondOptions, confirmed + ".tripVersion").getFirst();
        asAdmin(post(PLANNING + "/orders/" + second + "/insertion-options/apply").contentType(MediaType.APPLICATION_JSON)
                .content("{\"tripId\":\"" + confirmedTrip + "\",\"version\":" + confirmedVersion + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stops.length()").value(2));
        assertThat(value("SELECT status FROM tms.transport_order WHERE id = '" + second + "'")).isEqualTo("PLANNED");
        assertThat(value("SELECT count(*) FROM tms.shipment_outbox_event WHERE trip_id = '" + confirmedTrip
                + "' AND event_type = 'SHIPMENT_CHANGED'")).isEqualTo("1");
    }

    // -----------------------------------------------------------------------------------------

    private void assign(String trip, String order) throws Exception {
        asAdmin(post(TRIPS + "/" + trip + "/assignments").contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"" + order + "\"}")).andExpect(status().isOk());
    }

    private void confirm(String run) throws Exception {
        asAdmin(post(PLANNING + "/runs/" + run + "/confirm").contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}")).andExpect(status().isOk());
    }

    private void dispatch(String trip, List<String> orders) throws Exception {
        String shipmentNumber = value("SELECT shipment_number FROM tms.trip WHERE id = '" + trip + "'");
        String plate = value("SELECT v.license_plate FROM tms.trip t JOIN tms.vehicle v ON v.id = t.vehicle_id"
                + " WHERE t.id = '" + trip + "'");
        List<String> lines = new ArrayList<>();
        for (String order : orders) {
            String reference = value("SELECT external_reference FROM tms.transport_order WHERE id = '" + order + "'");
            lines.add("""
                    {"externalSource":"SAPB1_PE","externalReference":"%s","warehouseOrderNumber":"ORR-%s",
                     "status":"SHIPPED","handlingUnits":1,"weightKg":100,
                     "lines":[{"lineNumber":1,"materialCode":"SKU-100","quantity":10,"uom":"UN","handlingUnitCode":"HU-%s"}]}
                    """.formatted(reference, reference, reference));
        }
        String reference = "SLS-DYN-" + SEQUENCE.incrementAndGet();
        String body = """
                {"sourceSystem":"EWM_EBIM","dispatchReference":"%s","revision":1,"transportReference":"%s",
                 "loadReference":"CRG-%s","warehouseCode":"CD01","actualDispatchAt":"%s",
                 "carrier":{"code":"TRDY","name":"Transportes Dinámicos"},"vehicle":{"licensePlate":"%s","type":"FURGON"},
                 "totals":{"handlingUnits":%d,"weightKg":%d},
                 "orders":[%s],
                 "document":{"format":"SLS","version":"LOGFIRE-1","contentType":"text/plain","content":"[H1]|CD01"}}
                """.formatted(reference, shipmentNumber, reference, OffsetDateTime.now(), plate, orders.size(),
                orders.size() * 100, lines.stream().collect(Collectors.joining(",")));
        mockMvc.perform(post("/integration/v1/dispatch-confirmations")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + warehouseToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        assertThat(value("SELECT status FROM tms.trip WHERE id = '" + trip + "'")).isEqualTo("IN_TRANSIT");
    }

    private String newRun(LocalDate date) throws Exception {
        String response = asAdmin(post(PLANNING + "/runs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"originId\":\"" + origin + "\",\"planningDate\":\"" + date + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.run.id");
    }

    private String newTrip(String runId, LocalDate date) throws Exception {
        String departure = date.atTime(6, 0).atZone(LIMA).toOffsetDateTime().toString();
        String response = asAdmin(post(PLANNING + "/runs/" + runId + "/trips").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleId\":\"" + vehicle() + "\",\"plannedDepartureAt\":\"" + departure
                                + "\",\"version\":0}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.trip.id");
    }

    private ResultActions asAdmin(AbstractMockHttpServletRequestBuilder<?> builder) throws Exception {
        return as(ADMIN_AUTH, COMPANY, builder);
    }

    private ResultActions asCarrier(AbstractMockHttpServletRequestBuilder<?> builder) throws Exception {
        return as(CARRIER_AUTH, COMPANY, builder);
    }

    private ResultActions asOtherTenant(AbstractMockHttpServletRequestBuilder<?> builder) throws Exception {
        return as(ADMIN_B_AUTH, COMPANY_B, builder);
    }

    private ResultActions as(UUID auth, UUID company, AbstractMockHttpServletRequestBuilder<?> builder)
            throws Exception {
        builder.header("Authorization", "Bearer " + TestJwts.validFor(auth));
        builder.header(ApiHeaders.COMPANY_ID, company.toString());
        return mockMvc.perform(builder);
    }

    private static String order(String destinationId, LocalDate serviceDate) {
        int number = SEQUENCE.incrementAndGet();
        String id = insertReturningId("INSERT INTO tms.transport_order (company_id, order_number, origin_id,"
                + " destination_id, service_date, status, total_weight_kg, total_volume_m3, total_pallets,"
                + " customer_name, external_source, external_reference) VALUES ('" + COMPANY + "', 'TO-DYN-"
                + String.format(Locale.ROOT, "%06d", number) + "', '" + origin + "', '" + destinationId + "', '"
                + serviceDate + "', 'READY_FOR_PLANNING', 100, 1, 1, 'Cliente SAC', 'SAPB1_PE', 'PED-DYN-"
                + number + "')");
        execute("INSERT INTO tms.transport_order_line (order_id, line_number, material_code, material_description,"
                + " quantity, uom) VALUES ('" + id + "', 1, 'SKU-100', 'Cemento', 10, 'UN')");
        return id;
    }

    private static String vehicle() {
        int number = SEQUENCE.incrementAndGet();
        String type = insertReturningId("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg,"
                + " max_volume_m3, max_pallets) VALUES ('" + COMPANY + "', 'DYN-TYPE-" + number
                + "', 'Type', 100000, 400, 1000)");
        return insertReturningId("INSERT INTO tms.vehicle (company_id, code, license_plate, carrier_id,"
                + " vehicle_type_id) VALUES ('" + COMPANY + "', 'DYN-VEH-" + number + "', '"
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
