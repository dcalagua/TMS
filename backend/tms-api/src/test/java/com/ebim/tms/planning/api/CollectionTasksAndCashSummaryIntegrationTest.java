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
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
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
 * V98 end to end (ADR-046): collection tasks (office, ERP upsert, auto-assignment on creation and on a trip's
 * confirmation, the driver collecting at the stop with the operator and driver scopes, idempotent replay, the
 * cash hand-over that includes them and a supplementary one), «Mi caja», the owner-level ceiling across two
 * carriers (E12) serialised on the order's terms (E13), the currency of terms fixed once collected (E14), and
 * the carrier boundary of the new table in Row Level Security.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(CollectionTasksAndCashSummaryIntegrationTest.Overrides.class)
class CollectionTasksAndCashSummaryIntegrationTest {

    private static final String PLANNING = "/api/v1/planning";
    private static final String TRIPS = PLANNING + "/trips";
    private static final String PORTAL = "/api/v1/portal/trips";
    private static final String TASKS = "/api/v1/collection-tasks";
    private static final String COD = "/api/v1/cash-on-delivery";
    private static final String SETTINGS = "/api/v1/admin/companies/current/cash-on-delivery-settings";
    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    private static final UUID ORGANIZATION = UUID.fromString("98989898-0000-4000-8000-000000000001");
    private static final UUID COMPANY = UUID.fromString("98989898-0000-4000-8000-0000000000c1");
    private static final UUID ADMIN_AUTH = UUID.fromString("98989898-0000-4000-8000-0000000000e1");
    private static final UUID SECOND_ADMIN_AUTH = UUID.fromString("98989898-0000-4000-8000-0000000000e2");
    private static final UUID OPERATOR_AUTH = UUID.fromString("98989898-0000-4000-8000-0000000000e3");
    private static final UUID DRIVER_ONE_AUTH = UUID.fromString("98989898-0000-4000-8000-0000000000e4");
    private static final UUID DRIVER_TWO_AUTH = UUID.fromString("98989898-0000-4000-8000-0000000000e5");
    private static final UUID OPERATOR_B_AUTH = UUID.fromString("98989898-0000-4000-8000-0000000000e6");

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private static String jdbcUrl;
    private static String origin;
    private static String destination;
    /** The tasks test's own customer, so the other test's trips never take its tasks. */
    private static String taskDestination;
    private static String carrier;
    private static String carrierB;
    private static String driverOne;
    private static String driverTwo;
    private static String adminUser;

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
    static void properties(DynamicPropertyRegistry registry) throws IOException {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_collection_tasks");
        seed();
        String root = Files.createTempDirectory("tms-tasks-evidence").toAbsolutePath().toString();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
        registry.add("tms.storage.evidence.mode", () -> "LOCAL");
        registry.add("tms.storage.evidence.root", () -> root);
    }

    private static void seed() {
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%1$s', 'TSK-ORG', 'Tasks Org');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%2$s', '%1$s', 'TSK-A', 'Distribuidora Tareas', 'America/Lima');
                INSERT INTO tms.company_settings (company_id, dispatch_confirmation_mode) VALUES ('%2$s', 'MANUAL');
                """.formatted(ORGANIZATION, COMPANY));
        officeUser(ADMIN_AUTH, "tsk.admin@example.invalid");
        officeUser(SECOND_ADMIN_AUTH, "tsk.supervisora@example.invalid");
        adminUser = value("SELECT id FROM tms.app_user WHERE email = 'tsk.admin@example.invalid'");
        origin = insertReturningId("INSERT INTO tms.location (company_id, code, name, external_system,"
                + " external_reference) VALUES ('" + COMPANY + "', 'CD-LIMA', 'CD Lima', 'EWM', 'CD01')");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + origin + "', 'ORIGIN')");
        destination = insertReturningId("INSERT INTO tms.location (company_id, code, name) VALUES ('" + COMPANY
                + "', 'BODEGA-T', 'Bodega Tareas')");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + destination + "', 'DESTINATION')");
        taskDestination = insertReturningId("INSERT INTO tms.location (company_id, code, name) VALUES ('" + COMPANY
                + "', 'BODEGA-T2', 'Bodega Tareas Dos')");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + taskDestination + "', 'DESTINATION')");
        carrier = insertReturningId("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type,"
                + " tax_id_value) VALUES ('" + COMPANY + "', 'TRSA', 'Transportes SA', 'RUC', '20100000019')");
        carrierB = insertReturningId("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type,"
                + " tax_id_value) VALUES ('" + COMPANY + "', 'TRSB', 'Transportes SB', 'RUC', '20100000027')");
        driverOne = driver("CH-01", "Pedro", "40404051");
        driverTwo = driver("CH-02", "Juan", "40404052");
        carrierLogin(OPERATOR_AUTH, "operador.tsk@example.invalid", carrier, null, "CARRIER_OPERATOR");
        carrierLogin(DRIVER_ONE_AUTH, "chofer.uno.tsk@example.invalid", carrier, driverOne, "CARRIER_DRIVER");
        carrierLogin(DRIVER_TWO_AUTH, "chofer.dos.tsk@example.invalid", carrier, driverTwo, "CARRIER_DRIVER");
        carrierLogin(OPERATOR_B_AUTH, "operador.b.tsk@example.invalid", carrierB, null, "CARRIER_OPERATOR");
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

    private static String driver(String code, String name, String document) {
        return insertReturningId("INSERT INTO tms.driver (company_id, code, first_name, last_name, document_type,"
                + " document_number, license_number, carrier_id) VALUES ('" + COMPANY + "', '" + code + "', '" + name
                + "', 'Ramírez', 'DNI', '" + document + "', 'Q" + document + "', '" + carrier + "')");
    }

    private static void carrierLogin(UUID auth, String email, String carrierId, String driverId, String role) {
        execute("""
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES ('%1$s', '%2$s', '%2$s');
                INSERT INTO tms.membership (app_user_id, organization_id, company_id, carrier_id, driver_id)
                SELECT id, '%3$s', '%4$s', '%5$s', %6$s FROM tms.app_user WHERE email = '%2$s';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = '%2$s'
                JOIN tms.role r ON r.code = '%7$s';
                """.formatted(auth, email, ORGANIZATION, COMPANY, carrierId,
                driverId == null ? "NULL" : "'" + driverId + "'", role));
    }

    @BeforeEach
    void tasksOn() throws Exception {
        settings(false, true).andExpect(status().isOk());
    }

    @AfterEach
    void tasksOff() throws Exception {
        settings(false, false).andExpect(status().isOk());
    }

    // -----------------------------------------------------------------------------------------

    @Test
    @DisplayName("collection tasks: the switch, office create and auto-assignment, ERP upsert, the driver collects"
            + " (driver and operator scope, other driver 404, idempotent replay), «Mi caja», hand-over with tasks and"
            + " a supplementary one, cancellation, export and RLS")
    void collectionTasksEndToEnd() throws Exception {
        // Off: nothing about tasks is written.
        settings(false, false).andExpect(status().isOk())
                .andExpect(jsonPath("$.collectWithoutDelivery").value(false));
        asUser(ADMIN_AUTH, post(TASKS).contentType(MediaType.APPLICATION_JSON).content(taskBody("F001-1", "300", null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(Matchers.containsString("cod-feature-disabled")));
        settings(false, true).andExpect(status().isOk());

        Shipment shipment = confirmedShipment(driverOne, carrier, nextDate(), taskDestination);
        // A task created now lands on the confirmed trip that stops at its customer.
        String created = asUser(ADMIN_AUTH, post(TASKS).contentType(MediaType.APPLICATION_JSON)
                        .content(taskBody("F001-1", "300", null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.tripId").value(shipment.tripId))
                .andExpect(jsonPath("$.assignmentSource").value("AUTO"))
                .andReturn().getResponse().getContentAsString();
        String task = JsonPath.read(created, "$.id");

        // The ERP's task: created, replayed unchanged, then updated; it lands on the same trip.
        String token = client("ERP", "integration.collection-task:write");
        String erpBody = """
                {"externalSource":"SAPB1_PE","externalReference":"FAC-9001","destinationCode":"BODEGA-T2",
                 "customerName":"Bodega Tareas SAC","documentType":"INVOICE","documentNumber":"F002-77",
                 "currency":"PEN","amount":%s,"acceptedMethods":["CASH","YAPE_PLIN"]}
                """;
        String erpTask = JsonPath.read(erp(token, erpBody.formatted("150.00")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.outcome").value("CREATED"))
                .andExpect(jsonPath("$.tripId").value(shipment.tripId))
                .andReturn().getResponse().getContentAsString(), "$.id");
        erp(token, erpBody.formatted("150.00")).andExpect(status().isOk()).andExpect(jsonPath("$.outcome").value("UNCHANGED"));
        erp(token, erpBody.formatted("200.00")).andExpect(status().isOk()).andExpect(jsonPath("$.outcome").value("UPDATED"));
        assertThat(value("SELECT created_by_client IS NOT NULL AND created_by IS NULL FROM tms.collection_task WHERE id = '"
                + erpTask + "'")).isEqualTo("t");

        // A task for a later day waits, and the trip of that day takes it when confirmed.
        LocalDate later = LocalDate.now(LIMA).plusDays(70 + SEQUENCE.incrementAndGet());
        String waiting = JsonPath.read(asUser(ADMIN_AUTH, post(TASKS).contentType(MediaType.APPLICATION_JSON)
                        .content(taskBody("F001-2", "80", later)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tripId").value(Matchers.nullValue()))
                .andReturn().getResponse().getContentAsString(), "$.id");
        Shipment laterShipment = confirmedShipment(driverTwo, carrier, later, taskDestination);
        assertThat(value("SELECT trip_id FROM tms.collection_task WHERE id = '" + waiting + "'"))
                .isEqualTo(laterShipment.tripId);
        assertThat(value("SELECT assignment_source FROM tms.collection_task WHERE id = '" + waiting + "'"))
                .isEqualTo("AUTO");

        dispatchFromOffice(shipment);
        String stop = stopIdOf(DRIVER_ONE_AUTH, shipment.tripId);
        asUser(DRIVER_ONE_AUTH, get(PORTAL + "/" + shipment.tripId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.stops[0].collectionTasks.length()").value(2))
                .andExpect(jsonPath("$.stops[0].collectionTasks[?(@.documentNumber == 'F001-1')].remaining")
                        .value(Matchers.contains(300.0)));
        // Another driver of the same carrier sees neither the trip nor the task.
        asUser(DRIVER_TWO_AUTH, get(PORTAL + "/" + shipment.tripId)).andExpect(status().isNotFound());
        collectTask(DRIVER_TWO_AUTH, shipment.tripId, stop, task, "k-other", "CASH", "10", false)
                .andExpect(status().isNotFound());

        // Not before the stop is reached; then the driver collects with a voucher; a replay records nothing.
        collectTask(DRIVER_ONE_AUTH, shipment.tripId, stop, task, "k-early", "CASH", "100", false)
                .andExpect(status().isConflict());
        stopAction(DRIVER_ONE_AUTH, shipment.tripId, stop, "arrive").andExpect(status().isOk());
        String key = "task-" + UUID.randomUUID();
        collectTask(DRIVER_ONE_AUTH, shipment.tripId, stop, task, key, "CASH", "100", true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stops[0].collectionTasks[?(@.documentNumber == 'F001-1')].remaining")
                        .value(Matchers.contains(200.0)))
                .andExpect(jsonPath("$.stops[0].collectionTasks[?(@.documentNumber == 'F001-1')].status")
                        .value(Matchers.contains("PARTIAL")));
        collectTask(DRIVER_ONE_AUTH, shipment.tripId, stop, task, key, "CASH", "100", true)
                .andExpect(status().isOk());
        assertThat(value("SELECT count(*) FROM tms.cod_collection WHERE collection_task_id = '" + task + "'"))
                .isEqualTo("1");
        // The same key on another task is a client bug.
        collectTask(DRIVER_ONE_AUTH, shipment.tripId, stop, erpTask, key, "CASH", "10", false)
                .andExpect(status().isConflict());
        // The operator collects on the carrier's trip; CREDIT is no way to collect a debt; the ceiling holds.
        collectTask(OPERATOR_AUTH, shipment.tripId, stop, erpTask, "op-" + UUID.randomUUID(), "YAPE_PLIN", "50", false)
                .andExpect(status().isOk());
        collectTask(OPERATOR_AUTH, shipment.tripId, stop, erpTask, "op-" + UUID.randomUUID(), "CREDIT", "5", false)
                .andExpect(status().isBadRequest());
        collectTask(DRIVER_ONE_AUTH, shipment.tripId, stop, task, "big-" + UUID.randomUUID(), "CASH", "200.01", false)
                .andExpect(status().isConflict());
        // Another carrier does not reach the task at all.
        collectTask(OPERATOR_B_AUTH, shipment.tripId, stop, task, "b-" + UUID.randomUUID(), "CASH", "1", false)
                .andExpect(status().isNotFound());

        // «Mi caja»: the driver's own day and the operator's carrier-wide one.
        LocalDate day = LocalDate.parse(value("SELECT planning_date FROM tms.trip WHERE id = '" + shipment.tripId + "'"));
        asUser(DRIVER_ONE_AUTH, get("/api/v1/portal/cash-summary").param("date", day.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope").value("DRIVER"))
                .andExpect(jsonPath("$.totals[0].currency").value("PEN"))
                .andExpect(jsonPath("$.totals[0].byMethod.cash").value(100.0))
                .andExpect(jsonPath("$.totals[0].byMethod.yapePlin").value(50.0))
                .andExpect(jsonPath("$.totals[0].toHandIn").value(100.0))
                .andExpect(jsonPath("$.totals[0].stillToCollect").value(350.0))
                .andExpect(jsonPath("$.trips[0].currencies[0].handover.status").value("NOT_COUNTED"))
                .andExpect(jsonPath("$.trips[0].stops[0].items.length()").value(2));
        asUser(OPERATOR_AUTH, get("/api/v1/portal/cash-summary").param("date", day.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope").value("CARRIER"))
                .andExpect(jsonPath("$.trips.length()").value(1));
        asUser(DRIVER_TWO_AUTH, get("/api/v1/portal/cash-summary").param("date", day.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trips.length()").value(0));
        asUser(ADMIN_AUTH, get("/api/v1/portal/cash-summary")).andExpect(status().isForbidden());

        // The hand-over counts the task's cash; four eyes.
        asUser(ADMIN_AUTH, post(COD + "/trips/" + shipment.tripId + "/handovers").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"PEN\",\"handedAmount\":100}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.handIn[0].live.expectedAmount").value(100.0))
                .andExpect(jsonPath("$.tasks.length()").value(2));
        String first = value("SELECT id FROM tms.cod_handover WHERE trip_id = '" + shipment.tripId + "'");
        asUser(SECOND_ADMIN_AUTH, post(COD + "/handovers/" + first + "/confirm").contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}")).andExpect(status().isOk());

        // E11: a payment after the confirmed count is handed in with a supplementary count.
        collectTask(DRIVER_ONE_AUTH, shipment.tripId, stop, task, "late-" + UUID.randomUUID(), "CASH", "50", false)
                .andExpect(status().isOk());
        asUser(ADMIN_AUTH, get(COD + "/trips/" + shipment.tripId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.handIn[0].counted").value(100.0))
                .andExpect(jsonPath("$.handIn[0].uncounted").value(50.0))
                .andExpect(jsonPath("$.handIn[0].confirmed.length()").value(1));
        asUser(ADMIN_AUTH, post(COD + "/trips/" + shipment.tripId + "/handovers").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"PEN\",\"handedAmount\":50}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.handIn[0].live.supplementNumber").value(1))
                .andExpect(jsonPath("$.handIn[0].live.expectedAmount").value(50.0));
        String supplement = value("SELECT id FROM tms.cod_handover WHERE trip_id = '" + shipment.tripId
                + "' AND supplement_number = 1");
        asUser(ADMIN_AUTH, post(COD + "/handovers/" + supplement + "/confirm").contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}")).andExpect(status().isConflict());
        asUser(SECOND_ADMIN_AUTH, post(COD + "/handovers/" + supplement + "/confirm")
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.handIn[0].uncounted").value(0.0))
                .andExpect(jsonPath("$.handIn[0].confirmed.length()").value(2));
        // Nothing more to count.
        asUser(ADMIN_AUTH, post(COD + "/trips/" + shipment.tripId + "/handovers").contentType(MediaType.APPLICATION_JSON)
                .content("{\"currency\":\"PEN\",\"handedAmount\":0}")).andExpect(status().isConflict());
        asUser(DRIVER_ONE_AUTH, get("/api/v1/portal/cash-summary").param("date", day.toString()))
                .andExpect(jsonPath("$.trips[0].currencies[0].handover.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.totals[0].handedIn").value(150.0));

        // The office reads the tasks; a collected one cannot be cancelled, an untouched one can.
        asUser(ADMIN_AUTH, get(TASKS).param("status", "PARTIAL")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2));
        asUser(ADMIN_AUTH, get(TASKS + "/" + task)).andExpect(status().isOk())
                .andExpect(jsonPath("$.collected").value(150.0))
                .andExpect(jsonPath("$.collections.length()").value(2));
        asUser(ADMIN_AUTH, post(TASKS + "/" + task + "/cancel").contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Duplicada\",\"version\":" + taskVersion(task) + "}"))
                .andExpect(status().isConflict());
        asUser(ADMIN_AUTH, post(TASKS + "/" + waiting + "/cancel").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Pagó en banco\",\"version\":" + taskVersion(waiting) + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.tripId").value(Matchers.nullValue()));
        // The currency of a task with collections is fixed.
        asUser(ADMIN_AUTH, put(TASKS + "/" + task).contentType(MediaType.APPLICATION_JSON)
                .content(taskBody("F001-1", "300", null).replace("\"PEN\"", "\"USD\"")
                        .replace("}", ",\"version\":" + taskVersion(task) + "}")))
                .andExpect(status().isConflict());

        // The export carries the task rows.
        String csv = asUser(ADMIN_AUTH, get(COD + "/export").param("from", day.toString()).param("to", day.toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(csv).contains("TASK").contains("F001-1").contains("F002-77");

        // RLS: carrier B's session sees none of these tasks; carrier A's sees its trip's and writes none.
        assertThat(asRuntimeRole(carrierB, null, "SELECT count(*) FROM tms.collection_task")).isEqualTo("0");
        assertThat(asRuntimeRole(carrier, driverOne, "SELECT count(*) FROM tms.collection_task")).isEqualTo("2");
        assertThat(asRuntimeRole(carrier, driverTwo, "SELECT count(*) FROM tms.collection_task WHERE id = '" + task
                + "'")).isEqualTo("0");
        assertThat(rowsWrittenAsRuntimeRole(carrier, null, "UPDATE tms.collection_task SET amount = 1 WHERE id = '"
                + task + "'")).isLessThanOrEqualTo(0);
    }

    @Test
    @DisplayName("E12/E13: the ceiling counts another carrier's payment, and waits on the order's terms lock")
    void ownerLevelCeilingAcrossCarriers() throws Exception {
        Shipment shipment = confirmedShipment(driverOne, carrier);
        Shipment other = confirmedShipment(null, carrierB);
        String otherStop = value("SELECT id FROM tms.trip_stop WHERE trip_id = '" + other.tripId + "' LIMIT 1");
        terms(shipment.orderId, "100.00");
        dispatchFromOffice(shipment);
        String stop = stopIdOf(DRIVER_ONE_AUTH, shipment.tripId);
        stopAction(DRIVER_ONE_AUTH, shipment.tripId, stop, "arrive").andExpect(status().isOk());
        deliver(DRIVER_ONE_AUTH, shipment.tripId, stop, shipment.orderId).andExpect(status().isOk());

        // Carrier B took 80 for this order on its own trip (an earlier attempt) - invisible to carrier A's session.
        insertCollection(shipment.orderId, other.tripId, otherStop, "80.00");
        assertThat(asRuntimeRole(carrier, driverOne, "SELECT count(*) FROM tms.cod_collection WHERE order_id = '"
                + shipment.orderId + "'")).isEqualTo("0");
        collect(DRIVER_ONE_AUTH, shipment.tripId, stop, shipment.orderId, "c-" + UUID.randomUUID(), "30")
                .andExpect(status().isConflict());
        asUser(DRIVER_ONE_AUTH, get(PORTAL + "/" + shipment.tripId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.stops[0].orders[0].cashOnDelivery.remaining").value(20.0));
        collect(DRIVER_ONE_AUTH, shipment.tripId, stop, shipment.orderId, "c-" + UUID.randomUUID(), "20")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stops[0].orders[0].cashOnDelivery.remaining").value(0.0));

        // E13: a second order; somebody holds its terms and records 80 meanwhile - the driver's 30 waits for the
        // lock and then sees the 80.
        Shipment second = confirmedShipment(driverOne, carrier);
        terms(second.orderId, "100.00");
        dispatchFromOffice(second);
        String secondStop = stopIdOf(DRIVER_ONE_AUTH, second.tripId);
        stopAction(DRIVER_ONE_AUTH, second.tripId, secondStop, "arrive").andExpect(status().isOk());
        deliver(DRIVER_ONE_AUTH, second.tripId, secondStop, second.orderId).andExpect(status().isOk());
        try (Connection holder = PostgresTestDatabase.connect(jdbcUrl)) {
            holder.setAutoCommit(false);
            try (var statement = holder.createStatement()) {
                statement.executeQuery("SELECT id FROM tms.order_cash_on_delivery WHERE order_id = '" + second.orderId
                        + "' FOR UPDATE").close();
                statement.executeUpdate(collectionInsert(second.orderId, other.tripId, otherStop, "80.00"));
            }
            CompletableFuture<Integer> attempt = CompletableFuture.supplyAsync(() -> {
                try {
                    return collect(DRIVER_ONE_AUTH, second.tripId, secondStop, second.orderId,
                            "c-" + UUID.randomUUID(), "30").andReturn().getResponse().getStatus();
                } catch (Exception failed) {
                    throw new IllegalStateException(failed);
                }
            });
            Thread.sleep(1500);
            assertThat(attempt).isNotDone();
            holder.commit();
            assertThat(attempt.get(30, TimeUnit.SECONDS)).isEqualTo(409);
        }
        assertThat(value("SELECT COALESCE(SUM(amount), 0) FROM tms.cod_collection WHERE order_id = '"
                + second.orderId + "'")).isEqualTo("80.00");

        // E14: the currency of terms with collections is fixed; the amount may still change.
        asUser(ADMIN_AUTH, put("/api/v1/orders/" + shipment.orderId + "/cash-on-delivery")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currency\":\"USD\",\"amount\":100,\"acceptedMethods\":[\"CASH\"]}"))
                .andExpect(status().isConflict());
        asUser(ADMIN_AUTH, put("/api/v1/orders/" + shipment.orderId + "/cash-on-delivery")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currency\":\"PEN\",\"amount\":110,\"acceptedMethods\":[\"CASH\"]}"))
                .andExpect(status().isOk());
        // E14: the order is due once - on its own trip, less what the other carrier's trip took.
        asUser(ADMIN_AUTH, get(COD + "/trips/" + shipment.tripId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.orders[0].dueOnTrip").value(30.0));
        asUser(ADMIN_AUTH, get(COD + "/trips/" + other.tripId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.orders[?(@.orderId == '" + shipment.orderId + "')].dueOnTrip")
                        .value(Matchers.contains(80.0)));
    }

    // -----------------------------------------------------------------------------------------

    private record Shipment(String tripId, String orderId) {
    }

    private Shipment confirmedShipment(String driverId, String carrierId) throws Exception {
        return confirmedShipment(driverId, carrierId, nextDate(), destination);
    }

    private static LocalDate nextDate() {
        return LocalDate.now(LIMA).plusDays(1 + SEQUENCE.incrementAndGet() % 40);
    }

    /** A trip with one order to the destination, a vehicle of the carrier and the driver, confirmed. */
    private Shipment confirmedShipment(String driverId, String carrierId, LocalDate date, String to) throws Exception {
        String order = order(date, to);
        String run = newRun(date);
        String trip = newTrip(run, date, carrierId);
        asUser(ADMIN_AUTH, post(TRIPS + "/" + trip + "/assignments").contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"" + order + "\"}")).andExpect(status().isOk());
        if (driverId != null) {
            asUser(ADMIN_AUTH, put(TRIPS + "/" + trip + "/driver").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"driverId\":\"" + driverId + "\",\"version\":" + version(trip) + "}"))
                    .andExpect(status().isOk());
        }
        asUser(ADMIN_AUTH, post(PLANNING + "/runs/" + run + "/confirm").contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}")).andExpect(status().isOk());
        return new Shipment(trip, order);
    }

    private void dispatchFromOffice(Shipment shipment) throws Exception {
        asUser(ADMIN_AUTH, post(TRIPS + "/" + shipment.tripId + "/ready").contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":" + version(shipment.tripId) + "}")).andExpect(status().isOk());
        asUser(ADMIN_AUTH, post(TRIPS + "/" + shipment.tripId + "/dispatch").contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":" + version(shipment.tripId) + "}")).andExpect(status().isOk());
    }

    private ResultActions settings(boolean onFailedDelivery, boolean withoutDelivery) throws Exception {
        return asUser(ADMIN_AUTH, put(SETTINGS).contentType(MediaType.APPLICATION_JSON)
                .content("{\"collectOnFailedDelivery\":" + onFailedDelivery + ",\"collectWithoutDelivery\":"
                        + withoutDelivery + "}"));
    }

    private void terms(String orderId, String amount) throws Exception {
        asUser(ADMIN_AUTH, put("/api/v1/orders/" + orderId + "/cash-on-delivery").contentType(MediaType.APPLICATION_JSON)
                .content("{\"currency\":\"PEN\",\"amount\":" + amount + ",\"acceptedMethods\":[\"CASH\"]}"))
                .andExpect(status().isOk());
    }

    private static String taskBody(String document, String amount, LocalDate collectFrom) {
        return "{\"destinationId\":\"" + taskDestination + "\",\"customerName\":\"Bodega Tareas SAC\","
                + "\"documentType\":\"INVOICE\",\"documentNumber\":\"" + document + "\",\"currency\":\"PEN\","
                + "\"amount\":" + amount + (collectFrom == null ? "" : ",\"collectFrom\":\"" + collectFrom + "\"") + "}";
    }

    private static String taskVersion(String task) {
        return value("SELECT version FROM tms.collection_task WHERE id = '" + task + "'");
    }

    private ResultActions erp(String token, String body) throws Exception {
        return mockMvc.perform(post("/integration/v1/collection-tasks")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions collectTask(UUID auth, String trip, String stop, String task, String key, String method,
            String amount, boolean voucher) throws Exception {
        MockMultipartHttpServletRequestBuilder request =
                multipart(PORTAL + "/" + trip + "/stops/" + stop + "/collection-tasks/" + task + "/collections");
        request.param("method", method);
        request.param("amount", amount);
        request.param("reference", "OP-" + amount);
        if (voucher) {
            request.file(new MockMultipartFile("voucher", "voucher.png", "image/png", png()));
        }
        request.header(ApiHeaders.IDEMPOTENCY_KEY, key);
        return asUser(auth, request);
    }

    private ResultActions collect(UUID auth, String trip, String stop, String order, String key, String amount)
            throws Exception {
        MockMultipartHttpServletRequestBuilder request =
                multipart(PORTAL + "/" + trip + "/stops/" + stop + "/orders/" + order + "/collections");
        request.param("method", "CASH");
        request.param("amount", amount);
        request.header(ApiHeaders.IDEMPOTENCY_KEY, key);
        return asUser(auth, request);
    }

    private ResultActions deliver(UUID auth, String trip, String stop, String order) throws Exception {
        MockMultipartHttpServletRequestBuilder request =
                multipart(PORTAL + "/" + trip + "/stops/" + stop + "/orders/" + order + "/delivery");
        request.param("result", "DELIVERED");
        request.param("receiverName", "María Quispe");
        request.header(ApiHeaders.IDEMPOTENCY_KEY, "d-" + UUID.randomUUID());
        return asUser(auth, request);
    }

    private ResultActions stopAction(UUID auth, String tripId, String stopId, String action) throws Exception {
        return asUser(auth, post(PORTAL + "/" + tripId + "/stops/" + stopId + "/" + action)
                .header(ApiHeaders.IDEMPOTENCY_KEY, UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content("{}"));
    }

    private String stopIdOf(UUID auth, String trip) throws Exception {
        String detail = asUser(auth, get(PORTAL + "/" + trip)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(detail, "$.stops[0].stopId");
    }

    private String newRun(LocalDate date) throws Exception {
        String response = asUser(ADMIN_AUTH, post(PLANNING + "/runs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"originId\":\"" + origin + "\",\"planningDate\":\"" + date + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.run.id");
    }

    private String newTrip(String runId, LocalDate date, String carrierId) throws Exception {
        String departure = date.atTime(8, 0).atZone(LIMA).toOffsetDateTime().toString();
        String response = asUser(ADMIN_AUTH, post(PLANNING + "/runs/" + runId + "/trips")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleId\":\"" + vehicle(carrierId) + "\",\"plannedDepartureAt\":\"" + departure
                                + "\",\"version\":0}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.trip.id");
    }

    private ResultActions asUser(UUID auth, AbstractMockHttpServletRequestBuilder<?> builder) throws Exception {
        builder.header("Authorization", "Bearer " + TestJwts.validFor(auth));
        builder.header(ApiHeaders.COMPANY_ID, COMPANY.toString());
        return mockMvc.perform(builder);
    }

    private static String version(String tripId) {
        return value("SELECT version FROM tms.trip WHERE id = '" + tripId + "'");
    }

    private static void insertCollection(String orderId, String tripId, String stopId, String amount) {
        execute(collectionInsert(orderId, tripId, stopId, amount));
    }

    private static String collectionInsert(String orderId, String tripId, String stopId, String amount) {
        return "INSERT INTO tms.cod_collection (company_id, trip_id, trip_stop_id, order_id, kind, method, currency,"
                + " amount, collected_at, source, recorded_by_app_user_id) VALUES ('" + COMPANY + "', '" + tripId
                + "', '" + stopId + "', '" + orderId + "', 'COLLECTION', 'CASH', 'PEN', " + amount + ", now(), 'OFFICE', '"
                + adminUser + "')";
    }

    private static byte[] png() throws IOException {
        BufferedImage image = new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.GREEN);
        graphics.fillRect(0, 0, 40, 30);
        graphics.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static String order(LocalDate serviceDate, String to) {
        int number = SEQUENCE.incrementAndGet();
        String id = insertReturningId("INSERT INTO tms.transport_order (company_id, order_number, origin_id,"
                + " destination_id, service_date, status, total_weight_kg, total_volume_m3, total_pallets,"
                + " customer_name, external_source, external_reference) VALUES ('" + COMPANY + "', 'TO-TSK-"
                + String.format(Locale.ROOT, "%06d", number) + "', '" + origin + "', '" + to + "', '"
                + serviceDate + "', 'READY_FOR_PLANNING', 1000, 10, 10, 'Bodega Tareas SAC', 'SAPB1_PE', 'PED-TSK-"
                + number + "')");
        execute("INSERT INTO tms.transport_order_line (order_id, line_number, material_code, material_description,"
                + " quantity, uom) VALUES ('" + id + "', 1, 'SKU-100', 'Gaseosa', 100, 'UN')");
        return id;
    }

    private static String vehicle(String carrierId) {
        int number = SEQUENCE.incrementAndGet();
        String type = insertReturningId("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg,"
                + " max_volume_m3, max_pallets) VALUES ('" + COMPANY + "', 'TSK-TYPE-" + number
                + "', 'Type', 100000, 400, 1000)");
        return insertReturningId("INSERT INTO tms.vehicle (company_id, code, license_plate, carrier_id,"
                + " vehicle_type_id) VALUES ('" + COMPANY + "', 'TSK-VEH-" + number + "', '"
                + String.format(Locale.ROOT, "T%02d-%03d", number % 100, number) + "', '" + carrierId + "', '" + type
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
