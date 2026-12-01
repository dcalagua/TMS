package com.ebim.tms.intelligence.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.integration.domain.IntegrationSecrets;
import com.ebim.tms.intelligence.application.AiAssistPort;
import com.ebim.tms.intelligence.application.AiAvailability;
import com.ebim.tms.intelligence.application.AiFeatures;
import com.ebim.tms.intelligence.application.AiRequest;
import com.ebim.tms.intelligence.application.AiResult;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.TestJwts;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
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
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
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

/**
 * IA-4 and IA-6 (ADR-035 addendum) end to end on PostgreSQL: the company switch, master resolution
 * against the caller's company only, creation through the ordinary order endpoint, the carrier
 * boundary of the driver assistant (service 404 and V83's RLS on the ledger) and the permission
 * gates. The model is a scripted {@link AiAssistPort}; no network, no key.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(AiIntakeAndDriverAssistIntegrationTest.Overrides.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AiIntakeAndDriverAssistIntegrationTest {

    private static final String INTAKE = "/api/v1/intelligence/orders/intake";
    private static final String PLANNING = "/api/v1/planning";
    private static final String PORTAL = "/api/v1/portal/trips";
    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final LocalDate SERVICE_DATE = LocalDate.now(LIMA).plusDays(3);

    private static final UUID ORGANIZATION = UUID.fromString("84848484-0000-4000-8000-000000000001");
    private static final UUID COMPANY_A = UUID.fromString("84848484-0000-4000-8000-0000000000c1");
    private static final UUID COMPANY_B = UUID.fromString("84848484-0000-4000-8000-0000000000c2");
    private static final UUID ADMIN_AUTH = UUID.fromString("84848484-0000-4000-8000-0000000000e1");
    private static final UUID VIEWER_AUTH = UUID.fromString("84848484-0000-4000-8000-0000000000e2");
    private static final UUID CARRIER_A_AUTH = UUID.fromString("84848484-0000-4000-8000-0000000000e3");
    private static final UUID CARRIER_B_AUTH = UUID.fromString("84848484-0000-4000-8000-0000000000e4");

    private static final String EMAIL = "Buenos días, para el viernes a Tottus Megaplasa 120 cajas SKU-100. Gracias.";

    static final List<String> CALLS = new CopyOnWriteArrayList<>();
    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private static String jdbcUrl;
    private static String originA;
    private static String storeA;
    private static String storeB;
    private static String carrierA;
    private static String carrierB;
    private static String warehouseToken;
    private static String tripA;

    @Autowired
    private MockMvc mockMvc;

    @TestConfiguration(proxyBeanMethods = false)
    static class Overrides {
        @Bean
        @Primary
        JwtDecoder testJwtDecoder() {
            return TestJwts.decoder();
        }

        @Bean
        @Primary
        AiAssistPort scriptedModel() {
            return new AiAssistPort() {
                @Override
                public AiAvailability availability() {
                    return AiAvailability.ENABLED;
                }

                @Override
                public String model() {
                    return "scripted-model";
                }

                @Override
                public AiResult complete(AiRequest request) {
                    CALLS.add(request.feature());
                    if (AiFeatures.DRIVER_INCIDENT_ASSIST.equals(request.feature())) {
                        return AiResult.ok("{\"category\":\"VEHICLE_BREAKDOWN\",\"description\":\"Se reventó una "
                                + "llanta en la Panamericana Norte; no puedo seguir.\",\"urgency\":\"HIGH\","
                                + "\"confidence\":\"HIGH\"}", "scripted-model", 300, 50);
                    }
                    return AiResult.ok("""
                            {"orders":[{"originCode":"","originName":"","destinationCode":"",
                              "destinationName":"Tottus Megaplasa","customerName":"Tottus","customerReference":"OC-77",
                              "serviceDate":"%s","priority":"NORMAL","windowStart":"08:00","windowEnd":"12:00",
                              "declaredWeightKg":"","declaredPallets":"",
                              "lines":[{"materialCode":"SKU-100","materialDescription":"Cemento","quantity":"120",
                                        "uom":"cajas","confidence":"HIGH"}],
                              "sourceExcerpt":"Tottus Megaplasa 120 cajas SKU-100",
                              "confidence":{"origin":"LOW","destination":"HIGH","customer":"MEDIUM",
                                            "serviceDate":"MEDIUM","window":"HIGH","lines":"HIGH"}}],
                             "warnings":[]}""".formatted(SERVICE_DATE), "scripted-model", 900, 300);
                }
            };
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_ai_intake_driver_assist");
        seed();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    private static void seed() {
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%1$s', 'AIX-ORG', 'AI Intake Org');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%2$s', '%1$s', 'AIX-A', 'Company A', 'America/Lima'),
                    ('%3$s', '%1$s', 'AIX-B', 'Company B', 'America/Lima');
                INSERT INTO tms.company_settings (company_id, dispatch_confirmation_mode)
                    VALUES ('%2$s', 'EXTERNAL_REQUIRED');
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES
                    ('%4$s', 'aix.admin@example.invalid', 'Office Admin'),
                    ('%5$s', 'aix.viewer@example.invalid', 'Office Viewer');
                """.formatted(ORGANIZATION, COMPANY_A, COMPANY_B, ADMIN_AUTH, VIEWER_AUTH));
        membership("aix.admin@example.invalid", COMPANY_A, "COMPANY_ADMIN");
        membership("aix.admin@example.invalid", COMPANY_B, "COMPANY_ADMIN");
        membership("aix.viewer@example.invalid", COMPANY_A, "VIEWER");

        originA = location(COMPANY_A, "CD-LIMA", "CD Lima", "ORIGIN", "CD01");
        storeA = location(COMPANY_A, "T-045", "TOTTUS MEGAPLAZA", "DESTINATION", null);
        location(COMPANY_A, "T-046", "TOTTUS PUENTE PIEDRA", "DESTINATION", null);
        // Company B has a store with the very same name: A must never resolve to it.
        location(COMPANY_B, "B-ORI", "CD Norte", "ORIGIN", null);
        storeB = location(COMPANY_B, "B-045", "TOTTUS MEGAPLAZA", "DESTINATION", null);

        carrierA = insertReturningId("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type,"
                + " tax_id_value) VALUES ('" + COMPANY_A + "', 'TRSA', 'Transportes SA', 'RUC', '20100000019')");
        carrierB = insertReturningId("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type,"
                + " tax_id_value) VALUES ('" + COMPANY_A + "', 'TRSB', 'Transportes SB', 'RUC', '20100000027')");
        carrierUser(CARRIER_A_AUTH, "chofer.aix.a@example.invalid", carrierA);
        carrierUser(CARRIER_B_AUTH, "chofer.aix.b@example.invalid", carrierB);
        warehouseToken = client("EWM", "integration.dispatch:write");
    }

    // --- IA-4 -----------------------------------------------------------------------------------

    @Test
    @Order(1)
    @DisplayName("AI off for the company: no drafts, no model call; the portal assistant says the same")
    void disabled() throws Exception {
        as(ADMIN_AUTH, COMPANY_A, post(INTAKE).contentType(MediaType.APPLICATION_JSON).content(body(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("COMPANY_DISABLED"))
                .andExpect(jsonPath("$.drafts.length()").value(0));

        tripA = dispatchedTrip(carrierA);
        classify(CARRIER_A_AUTH, tripA, "{\"context\":\"INCIDENT\",\"text\":\"se reventó la llanta\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("COMPANY_DISABLED"))
                .andExpect(jsonPath("$.category").doesNotExist())
                .andExpect(jsonPath("$.allowed[0]").value("TRAFFIC_DELAY"));
        assertThat(CALLS).isEmpty();
    }

    @Test
    @Order(2)
    @DisplayName("AI on: drafts resolved against company A's masters only, metered to A")
    void draftsResolvedInTheCallersCompany() throws Exception {
        as(ADMIN_AUTH, COMPANY_A, put("/api/v1/intelligence/settings").contentType(MediaType.APPLICATION_JSON)
                .content("{\"aiEnabled\":true}")).andExpect(status().isOk());

        String response = as(ADMIN_AUTH, COMPANY_A, post(INTAKE).contentType(MediaType.APPLICATION_JSON)
                        .content(body(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("GENERATED"))
                .andExpect(jsonPath("$.drafts.length()").value(1))
                .andExpect(jsonPath("$.readyCount").value(1))
                .andExpect(jsonPath("$.drafts[0].origin.status").value("RESOLVED"))
                .andExpect(jsonPath("$.drafts[0].origin.matchedBy").value("ONLY_ONE"))
                .andExpect(jsonPath("$.drafts[0].origin.id").value(originA))
                .andExpect(jsonPath("$.drafts[0].destination.status").value("RESOLVED"))
                .andExpect(jsonPath("$.drafts[0].destination.matchedBy").value("NAME"))
                .andExpect(jsonPath("$.drafts[0].destination.id").value(storeA))
                .andExpect(jsonPath("$.drafts[0].lines[0].uom").value("CJ"))
                .andExpect(jsonPath("$.drafts[0].lines[0].material.status").value("UNKNOWN"))
                .andReturn().getResponse().getContentAsString();
        assertThat(response).doesNotContain(storeB, "B-045");
        assertThat(CALLS).containsExactly(AiFeatures.ORDER_INTAKE);
        assertThat(value("SELECT count(*) FROM tms.ai_usage WHERE company_id = '" + COMPANY_A
                + "' AND feature = 'ORDER_INTAKE' AND carrier_id IS NULL")).isEqualTo("1");

        // Nothing was created by reading; the person's click goes through the ordinary endpoint.
        assertThat(value("SELECT count(*) FROM tms.transport_order WHERE customer_reference = 'OC-77'"))
                .isEqualTo("0");
        String order = """
                {"originId":"%s","destinationId":"%s","customerName":"Tottus","customerReference":"OC-77",
                 "serviceDate":"%s","priority":"NORMAL","requestedWindowStart":"08:00","requestedWindowEnd":"12:00",
                 "lines":[{"materialCode":"SKU-100","materialDescription":"Cemento","quantity":120,"uom":"CJ"}]}
                """.formatted(JsonPath.<String>read(response, "$.drafts[0].origin.id"),
                JsonPath.<String>read(response, "$.drafts[0].destination.id"), SERVICE_DATE);
        as(ADMIN_AUTH, COMPANY_A, post("/api/v1/orders").contentType(MediaType.APPLICATION_JSON).content(order))
                .andExpect(status().isCreated());
        assertThat(value("SELECT count(*) FROM tms.transport_order WHERE customer_reference = 'OC-77' AND company_id = '"
                + COMPANY_A + "'")).isEqualTo("1");
    }

    @Test
    @Order(3)
    @DisplayName("gates: a VIEWER cannot create orders so gets no drafts; company B has AI off; text is required")
    void intakeGates() throws Exception {
        as(VIEWER_AUTH, COMPANY_A, post(INTAKE).contentType(MediaType.APPLICATION_JSON).content(body(EMAIL)))
                .andExpect(status().isForbidden());
        as(ADMIN_AUTH, COMPANY_B, post(INTAKE).contentType(MediaType.APPLICATION_JSON).content(body(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("COMPANY_DISABLED"));
        as(ADMIN_AUTH, COMPANY_A, post(INTAKE).contentType(MediaType.APPLICATION_JSON).content(body(" ")))
                .andExpect(status().isBadRequest());
        // A messy spreadsheet uploaded as a file: read by the import's own parser, then the same flow.
        as(ADMIN_AUTH, COMPANY_A, multipart(INTAKE + "/file").file(new MockMultipartFile("file", "pedidos.csv",
                        "text/csv", "tienda;sku;cant\nTottus Megaplasa;SKU-100;120\n".getBytes(StandardCharsets.UTF_8))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("GENERATED"))
                .andExpect(jsonPath("$.source").value("SPREADSHEET"))
                .andExpect(jsonPath("$.drafts[0].destination.id").value(storeA));
        // A carrier user is not an order taker.
        as(CARRIER_A_AUTH, COMPANY_A, post(INTAKE).contentType(MediaType.APPLICATION_JSON).content(body(EMAIL)))
                .andExpect(status().isForbidden());
    }

    // --- IA-6 -----------------------------------------------------------------------------------

    @Test
    @Order(4)
    @DisplayName("the driver gets a suggestion from the catalogue, metered to the carrier; nothing is reported")
    void driverAssist() throws Exception {
        classify(CARRIER_A_AUTH, tripA, "{\"context\":\"INCIDENT\",\"text\":\"se revento la llanta en la"
                + " panamericana no puedo seguir\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("GENERATED"))
                .andExpect(jsonPath("$.category").value("VEHICLE_BREAKDOWN"))
                .andExpect(jsonPath("$.urgency").value("HIGH"))
                .andExpect(jsonPath("$.description").value(org.hamcrest.Matchers.startsWith("Se reventó")));

        assertThat(value("SELECT count(*) FROM tms.ai_usage WHERE feature = 'DRIVER_INCIDENT_ASSIST' AND carrier_id = '"
                + carrierA + "'")).isEqualTo("1");
        // A suggestion is not a report.
        assertThat(value("SELECT count(*) FROM tms.trip_exception WHERE trip_id = '" + tripA + "'")).isEqualTo("0");
    }

    @Test
    @Order(5)
    @DisplayName("carrier boundary: another carrier's trip is 404, the office has no portal permission, RLS hides the ledger")
    void driverAssistBoundary() throws Exception {
        classify(CARRIER_B_AUTH, tripA, "{\"context\":\"INCIDENT\",\"text\":\"tráfico\"}")
                .andExpect(status().isNotFound());
        classify(ADMIN_AUTH, tripA, "{\"context\":\"INCIDENT\",\"text\":\"tráfico\"}")
                .andExpect(status().isForbidden());
        classify(CARRIER_A_AUTH, tripA, "{\"context\":\"STOP_FAILURE\",\"text\":\"cerrado\",\"stopId\":\""
                + UUID.randomUUID() + "\"}")
                .andExpect(status().isNotFound());
        classify(CARRIER_A_AUTH, tripA, "{\"context\":\"DELIVERY\",\"text\":\"rechazó\"}")
                .andExpect(status().isBadRequest());

        // V83: a carrier transaction sees only its own carrier's metering, never the office's.
        assertThat(asRuntimeRole(carrierA, "SELECT count(*) FROM tms.ai_usage")).isEqualTo("1");
        assertThat(asRuntimeRole(carrierB, "SELECT count(*) FROM tms.ai_usage")).isEqualTo("0");
        assertThat(asRuntimeRole(null, "SELECT count(*) FROM tms.ai_usage")).isEqualTo("3");
        // ...and may write only its own driver-assist rows.
        assertThat(writeAsRuntimeRole(carrierA, "INSERT INTO tms.ai_usage (company_id, feature, model, input_tokens,"
                + " output_tokens, outcome, carrier_id) VALUES ('" + COMPANY_A + "', 'ORDER_INTAKE', 'm', 1, 1, 'OK', '"
                + carrierA + "')")).isFalse();
        assertThat(writeAsRuntimeRole(carrierA, "INSERT INTO tms.ai_usage (company_id, feature, model, input_tokens,"
                + " output_tokens, outcome, carrier_id) VALUES ('" + COMPANY_A + "', 'DRIVER_INCIDENT_ASSIST', 'm', 1,"
                + " 1, 'OK', '" + carrierB + "')")).isFalse();
    }

    @Test
    @Order(6)
    @DisplayName("security review NS-06: the office's spend counts against a driver's budget check, though RLS hides it")
    void carrierSeesTheCompanyBudget() throws Exception {
        // The office spends the whole day's budget (default 200000). A carrier transaction cannot see that row,
        // yet the driver must be refused - the ceiling is the company's, not one carrier's.
        execute("INSERT INTO tms.ai_usage (company_id, feature, model, input_tokens, output_tokens, outcome)"
                + " VALUES ('" + COMPANY_A + "', 'ORDER_INTAKE', 'scripted-model', 200000, 0, 'OK')");
        assertThat(asRuntimeRole(carrierA, "SELECT count(*) FROM tms.ai_usage WHERE carrier_id IS NULL"))
                .isEqualTo("0");
        int before = CALLS.size();

        classify(CARRIER_A_AUTH, tripA, "{\"context\":\"INCIDENT\",\"text\":\"el camion no arranca en el km 40\"}")
                .andExpect(status().isTooManyRequests());

        assertThat(CALLS).hasSize(before);
        assertThat(value("SELECT count(*) FROM tms.ai_usage WHERE outcome = 'BUDGET_EXHAUSTED' AND carrier_id = '"
                + carrierA + "'")).isEqualTo("1");
    }

    // --- helpers -------------------------------------------------------------------------------

    private static String body(String text) {
        return "{\"text\":\"" + text + "\",\"source\":\"EMAIL\"}";
    }

    private ResultActions classify(UUID auth, String trip, String json) throws Exception {
        return as(auth, COMPANY_A, post(PORTAL + "/" + trip + "/assist/classify-problem")
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions as(UUID auth, UUID company, AbstractMockHttpServletRequestBuilder<?> builder)
            throws Exception {
        builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwts.validFor(auth));
        builder.header(ApiHeaders.COMPANY_ID, company.toString());
        return mockMvc.perform(builder);
    }

    /** A trip of {@code carrier} that the warehouse dispatched - the only kind the portal shows. */
    private String dispatchedTrip(String carrier) throws Exception {
        LocalDate date = LocalDate.now(LIMA).minusDays(10);
        int number = SEQUENCE.incrementAndGet();
        String order = insertReturningId("INSERT INTO tms.transport_order (company_id, order_number, origin_id,"
                + " destination_id, service_date, status, total_weight_kg, total_volume_m3, total_pallets,"
                + " customer_name, external_source, external_reference) VALUES ('" + COMPANY_A + "', 'TO-AIX-"
                + String.format(Locale.ROOT, "%06d", number) + "', '" + originA + "', '" + storeA + "', '" + date
                + "', 'READY_FOR_PLANNING', 1000, 10, 10, 'Tottus', 'SAPB1_PE', 'PED-AIX-" + number + "')");
        execute("INSERT INTO tms.transport_order_line (order_id, line_number, material_code, material_description,"
                + " quantity, uom) VALUES ('" + order + "', 1, 'SKU-100', 'Cemento', 100, 'UN')");
        String run = JsonPath.read(as(ADMIN_AUTH, COMPANY_A, post(PLANNING + "/runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"originId\":\"" + originA + "\",\"planningDate\":\"" + date + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.run.id");
        String departure = date.atTime(8, 0).atZone(LIMA).toOffsetDateTime().toString();
        String trip = JsonPath.read(as(ADMIN_AUTH, COMPANY_A, post(PLANNING + "/runs/" + run + "/trips")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleId\":\"" + vehicle(carrier) + "\",\"plannedDepartureAt\":\"" + departure
                                + "\",\"version\":0}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.trip.id");
        as(ADMIN_AUTH, COMPANY_A, post(PLANNING + "/trips/" + trip + "/assignments")
                .contentType(MediaType.APPLICATION_JSON).content("{\"orderId\":\"" + order + "\"}"))
                .andExpect(status().isOk());
        as(ADMIN_AUTH, COMPANY_A, post(PLANNING + "/runs/" + run + "/confirm")
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
                .andExpect(status().isOk());
        String shipmentNumber = value("SELECT shipment_number FROM tms.trip WHERE id = '" + trip + "'");
        String plate = value("SELECT v.license_plate FROM tms.trip t JOIN tms.vehicle v ON v.id = t.vehicle_id"
                + " WHERE t.id = '" + trip + "'");
        String reference = "SLS-AIX-" + number;
        String dispatch = """
                {"sourceSystem":"EWM_EBIM","dispatchReference":"%s","revision":1,"transportReference":"%s",
                 "loadReference":"CRG-%s","warehouseCode":"CD01","actualDispatchAt":"%s",
                 "carrier":{"code":"TRSA","name":"Transportes SA"},"vehicle":{"licensePlate":"%s","type":"FURGON"},
                 "totals":{"handlingUnits":2,"weightKg":1000},
                 "orders":[{"externalSource":"SAPB1_PE","externalReference":"PED-AIX-%d","warehouseOrderNumber":"ORR-1",
                   "status":"SHIPPED","handlingUnits":2,"weightKg":1000,
                   "lines":[{"lineNumber":1,"materialCode":"SKU-100","quantity":100,"uom":"UN","handlingUnitCode":"HU-1"}]}],
                 "document":{"format":"SLS","version":"LOGFIRE-1","contentType":"text/plain","content":"[H1]|CD01"}}
                """.formatted(reference, shipmentNumber, reference, OffsetDateTime.now(), plate, number);
        mockMvc.perform(post("/integration/v1/dispatch-confirmations")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + warehouseToken)
                        .contentType(MediaType.APPLICATION_JSON).content(dispatch))
                .andExpect(status().isCreated());
        return trip;
    }

    private static String vehicle(String carrier) {
        int number = SEQUENCE.incrementAndGet();
        String type = insertReturningId("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg,"
                + " max_volume_m3, max_pallets) VALUES ('" + COMPANY_A + "', 'AIX-TYPE-" + number
                + "', 'Type', 100000, 400, 1000)");
        return insertReturningId("INSERT INTO tms.vehicle (company_id, code, license_plate, carrier_id,"
                + " vehicle_type_id) VALUES ('" + COMPANY_A + "', 'AIX-VEH-" + number + "', '"
                + String.format(Locale.ROOT, "X%02d-%03d", number % 100, number) + "', '" + carrier + "', '" + type
                + "')");
    }

    private static String location(UUID company, String code, String name, String role, String externalReference) {
        String id = insertReturningId("INSERT INTO tms.location (company_id, code, name"
                + (externalReference == null ? "" : ", external_system, external_reference") + ") VALUES ('" + company
                + "', '" + code + "', '" + name + "'"
                + (externalReference == null ? "" : ", 'EWM', '" + externalReference + "'") + ")");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + id + "', '" + role + "')");
        return id;
    }

    private static void membership(String email, UUID companyId, String roleCode) {
        execute("INSERT INTO tms.membership (app_user_id, organization_id, company_id) SELECT id, '" + ORGANIZATION
                + "', '" + companyId + "' FROM tms.app_user WHERE email = '" + email + "'");
        execute("INSERT INTO tms.membership_role (membership_id, role_id) SELECT m.id, r.id FROM tms.membership m"
                + " JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = '" + email + "' JOIN tms.role r"
                + " ON r.code = '" + roleCode + "' WHERE m.company_id = '" + companyId + "'");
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
                """.formatted(auth, email, ORGANIZATION, COMPANY_A, carrier));
    }

    private static String client(String name, String scope) {
        String clientId = IntegrationSecrets.newClientId();
        String secret = IntegrationSecrets.newSecret();
        String rowId = insertReturningId("INSERT INTO tms.integration_client (company_id, client_id, name,"
                + " secret_hash) VALUES ('" + COMPANY_A + "', '" + clientId + "', '" + name + "', '"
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

    /** True when the runtime role could write the row; false when RLS refused it (42501). */
    private static boolean writeAsRuntimeRole(String carrier, String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl)) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                scopeTo(statement, carrier);
                statement.executeUpdate(sql);
                return true;
            } catch (SQLException refused) {
                if ("42501".equals(refused.getSQLState())) {
                    return false;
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
        statement.execute("SELECT set_config('tms.company_id', '" + COMPANY_A + "', true), set_config("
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
