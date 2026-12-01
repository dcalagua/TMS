package com.ebim.tms.intelligence.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.intelligence.application.AiAssistPort;
import com.ebim.tms.intelligence.application.AiAvailability;
import com.ebim.tms.intelligence.application.AiContent;
import com.ebim.tms.intelligence.application.AiFeatures;
import com.ebim.tms.intelligence.application.AiRequest;
import com.ebim.tms.intelligence.application.AiResult;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.TestJwts;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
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
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * «Importación inteligente» end to end on PostgreSQL: the AI-off path (preset), what the model is sent
 * (labels and masked samples, metered), duplicates against the caller's company only, writes through
 * the modules' own services (audit included), commit idempotency, the permission gates, and the
 * vehicle, driver and order targets. The model is a scripted {@link AiAssistPort}: no network, no key.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(SmartImportApiIntegrationTest.Overrides.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class SmartImportApiIntegrationTest {

    private static final String ANALYZE = "/api/v1/intelligence/import/analyze";
    private static final String COMMIT = "/api/v1/intelligence/import/commit";
    private static final LocalDate SERVICE_DATE = LocalDate.now(ZoneId.of("America/Lima")).plusDays(5);

    private static final UUID ORGANIZATION = UUID.fromString("91919191-0000-4000-8000-000000000001");
    private static final UUID COMPANY_A = UUID.fromString("91919191-0000-4000-8000-0000000000c1");
    private static final UUID COMPANY_B = UUID.fromString("91919191-0000-4000-8000-0000000000c2");
    private static final UUID ADMIN_AUTH = UUID.fromString("91919191-0000-4000-8000-0000000000e1");
    private static final UUID VIEWER_AUTH = UUID.fromString("91919191-0000-4000-8000-0000000000e2");

    /** «Grupo Valle Norte», exported Drivin-style. */
    private static final String CUSTOMERS = """
            Código cliente,Nombre,Dirección,Comuna/Distrito,Latitud,Longitud,Ventana horaria,Tiempo de servicio (min),Teléfono,Email
            VN-001,Bodega Santa Rosa,Av. Túpac Amaru 1550,COMAS,-11.9367,-77.0563,08:00-12:00,15,+51 987 654 321,compras@santarosa.pe
            VN-002,Minimarket Los Andes,Jr. Los Andes 245,Independencia,,,09:00-13:00,10,987123456,
            VN-003,Panadería El Trigal,Av. Universitaria 3020,distrito de los olivos,-11.9701,-77.0731,07:00-10:00,20,,
            """;

    static final List<String> PROMPTS = new CopyOnWriteArrayList<>();

    private static String jdbcUrl;
    private static final ObjectMapper JSON = JsonMapper.builder().build();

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
                    PROMPTS.add(request.feature() + "|" + ((AiContent.Text) request.content().get(0)).text());
                    return AiResult.ok("""
                            {"mappings":[
                              {"column":"Código cliente","field":"code","transform":"NONE","confidence":"HIGH","reason":"Código"},
                              {"column":"Nombre","field":"name","transform":"NONE","confidence":"HIGH","reason":"Nombre"},
                              {"column":"Comuna/Distrito","field":"district","transform":"DISTRICT","confidence":"HIGH","reason":"Comuna"},
                              {"column":"Ventana horaria","field":"windowStart","transform":"RANGE_START","confidence":"MEDIUM","reason":"Ventana"},
                              {"column":"Ventana horaria","field":"windowEnd","transform":"RANGE_END","confidence":"MEDIUM","reason":"Ventana"},
                              {"column":"No existe","field":"address","transform":"NONE","confidence":"LOW","reason":"Inventada"}
                            ],"notes":[]}""", "scripted-model", 800, 150);
                }
            };
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_smart_import");
        seed();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    private static void seed() {
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%1$s', 'SMI-ORG', 'Smart Import Org');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%2$s', '%1$s', 'SMI-A', 'Grupo Valle Norte', 'America/Lima'),
                    ('%3$s', '%1$s', 'SMI-B', 'Otra empresa', 'America/Lima');
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES
                    ('%4$s', 'smi.admin@example.invalid', 'Office Admin'),
                    ('%5$s', 'smi.viewer@example.invalid', 'Office Viewer');
                """.formatted(ORGANIZATION, COMPANY_A, COMPANY_B, ADMIN_AUTH, VIEWER_AUTH));
        membership("smi.admin@example.invalid", COMPANY_A, "COMPANY_ADMIN");
        membership("smi.admin@example.invalid", COMPANY_B, "COMPANY_ADMIN");
        membership("smi.viewer@example.invalid", COMPANY_A, "VIEWER");

        // A already has VN-001; B has a VN-002 that A must never see as a duplicate.
        location(COMPANY_A, "VN-001", "BODEGA SANTA ROSA", "DESTINATION");
        location(COMPANY_A, "CD-NORTE", "CD Norte", "ORIGIN");
        location(COMPANY_B, "VN-002", "MINIMARKET LOS ANDES", "DESTINATION");
        execute("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg, max_volume_m3, max_pallets)"
                + " VALUES ('" + COMPANY_A + "', 'C2', 'Camión 2 ejes', 8000, 30, 10)");
    }

    // --- customers -------------------------------------------------------------------------------

    @Test
    @Order(1)
    @DisplayName("AI off: the Drivin preset maps the export; duplicates are this company's only; no model call")
    void presetWithoutAi() throws Exception {
        String response = analyze(ADMIN_AUTH, COMPANY_A, "CUSTOMERS", CUSTOMERS, "DRIVIN", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("COMPANY_DISABLED"))
                .andExpect(jsonPath("$.mappingSource").value("PRESET"))
                .andExpect(jsonPath("$.mappingBlocking").value(false))
                .andExpect(jsonPath("$.rowCount").value(3))
                .andExpect(jsonPath("$.rows[0].status").value("DUPLICATE"))
                .andExpect(jsonPath("$.rows[0].duplicate.existingCode").value("VN-001"))
                .andExpect(jsonPath("$.rows[1].status").value("VALID"))
                .andExpect(jsonPath("$.rows[1].geocode.plan").exists())
                .andExpect(jsonPath("$.rows[2].values.district").value("Los Olivos"))
                .andExpect(jsonPath("$.geocoding.withCoordinates").value(2))
                .andReturn().getResponse().getContentAsString();
        assertThat(PROMPTS).isEmpty();
        assertThat((String) JsonPath.read(response, "$.fileHash")).hasSize(64);
    }

    @Test
    @Order(2)
    @DisplayName("AI on: the model sees labels and masked samples only, is metered, and its invented column is dropped")
    void aiProposal() throws Exception {
        as(ADMIN_AUTH, COMPANY_A, put("/api/v1/intelligence/settings").contentType(MediaType.APPLICATION_JSON)
                .content("{\"aiEnabled\":true}")).andExpect(status().isOk());

        analyze(ADMIN_AUTH, COMPANY_A, "CUSTOMERS", CUSTOMERS, "DRIVIN", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("GENERATED"))
                .andExpect(jsonPath("$.mappingSource").value("AI"))
                .andExpect(jsonPath("$.mappingIssues[?(@.code == 'AI_LINE_DROPPED')]").exists())
                .andExpect(jsonPath("$.mapping[?(@.field == 'address')].column").value("Dirección"))
                .andExpect(jsonPath("$.mapping[?(@.field == 'code')].source").value("AI"));

        assertThat(PROMPTS).hasSize(1);
        String prompt = PROMPTS.get(0);
        assertThat(prompt).startsWith(AiFeatures.SMART_IMPORT_MAPPING + "|")
                .contains("Código cliente", "Ventana horaria", "08:00-12:00")
                .doesNotContain("987 654 321", "987123456", "compras@santarosa.pe", "Túpac", "Bodega Santa Rosa",
                        "Panadería", "Universitaria", "VN-001", COMPANY_A.toString());
        assertThat(value("SELECT count(*) FROM tms.ai_usage WHERE company_id = '" + COMPANY_A
                + "' AND feature = 'SMART_IMPORT_MAPPING'")).isEqualTo("1");
    }

    @Test
    @Order(3)
    @DisplayName("commit writes through LocationService (audited), a second send creates nothing, B is untouched")
    void commitCustomers() throws Exception {
        String analysis = analyze(ADMIN_AUTH, COMPANY_A, "CUSTOMERS", CUSTOMERS, "DRIVIN", null)
                .andReturn().getResponse().getContentAsString();
        String body = commitBody(analysis, "CUSTOMERS", "DRIVIN", List.of(2, 3, 4));

        as(ADMIN_AUTH, COMPANY_A, post(COMMIT).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(2))
                .andExpect(jsonPath("$.skipped").value(1))
                .andExpect(jsonPath("$.failed").value(0))
                .andExpect(jsonPath("$.withoutCoordinates").value(1))
                .andExpect(jsonPath("$.rows[0].outcome").value("SKIPPED_DUPLICATE"))
                .andExpect(jsonPath("$.rows[1].outcome").value("CREATED"));

        assertThat(value("SELECT location_type || '|' || district || '|' || delivery_instructions || '|' || contact_phone"
                + " FROM tms.location WHERE company_id = '" + COMPANY_A + "' AND code = 'VN-002'"))
                .isEqualTo("CUSTOMER|Independencia|Horario de recepción 09:00-13:00|987123456");
        assertThat(value("SELECT count(*) FROM tms.audit_event WHERE company_id = '" + COMPANY_A
                + "' AND aggregate_type = 'LOCATION' AND action = 'CREATE'")).isEqualTo("2");

        // The same batch again - a retry, a double click: nothing twice.
        as(ADMIN_AUTH, COMPANY_A, post(COMMIT).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(0))
                .andExpect(jsonPath("$.skipped").value(3));
        assertThat(value("SELECT count(*) FROM tms.location WHERE company_id = '" + COMPANY_A + "'")).isEqualTo("4");
        assertThat(value("SELECT count(*) FROM tms.location WHERE company_id = '" + COMPANY_B + "'")).isEqualTo("1");
        assertThat(value("SELECT name FROM tms.location WHERE company_id = '" + COMPANY_B + "' AND code = 'VN-002'"))
                .isEqualTo("MINIMARKET LOS ANDES");
    }

    @Test
    @Order(4)
    @DisplayName("tenant isolation: company B previews against its own masters only")
    void tenantIsolation() throws Exception {
        analyze(ADMIN_AUTH, COMPANY_B, "CUSTOMERS", CUSTOMERS, "DRIVIN", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].status").value("VALID"))
                .andExpect(jsonPath("$.rows[1].status").value("DUPLICATE"))
                .andExpect(jsonPath("$.rows[2].status").value("VALID"));
    }

    @Test
    @Order(5)
    @DisplayName("gates: a viewer may neither analyse nor commit; a malformed batch is a 400")
    void gates() throws Exception {
        analyze(VIEWER_AUTH, COMPANY_A, "CUSTOMERS", CUSTOMERS, null, null).andExpect(status().isForbidden());
        as(VIEWER_AUTH, COMPANY_A, post(COMMIT).contentType(MediaType.APPLICATION_JSON).content("""
                {"target":"CUSTOMERS","fileHash":"%s","rows":[{"rowNumber":2,"values":{"name":"X"}}]}"""
                .formatted("a".repeat(64)))).andExpect(status().isForbidden());
        as(ADMIN_AUTH, COMPANY_A, post(COMMIT).contentType(MediaType.APPLICATION_JSON).content("""
                {"target":"CUSTOMERS","fileHash":"not-a-hash","rows":[]}""")).andExpect(status().isBadRequest());
        analyze(ADMIN_AUTH, COMPANY_A, "CUSTOMERS", "solo,una\n", null, null).andExpect(status().isBadRequest());
    }

    // --- fleet and orders ------------------------------------------------------------------------

    @Test
    @Order(6)
    @DisplayName("vehicles: plate as code, tonnes to kg, an unknown type fails alone")
    void vehicles() throws Exception {
        String csv = """
                Patente,Tipo de vehículo,Capacidad (ton),Capacidad m3
                abc-123,C2,"3,5",18
                BCD-456,C9,10,40
                """;
        String analysis = analyze(ADMIN_AUTH, COMPANY_A, "VEHICLES", csv, "AUTO", "false")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].status").value("VALID"))
                .andExpect(jsonPath("$.rows[0].values.maxWeightOverrideKg").value("3500"))
                .andExpect(jsonPath("$.rows[1].status").value("ERROR"))
                .andReturn().getResponse().getContentAsString();
        as(ADMIN_AUTH, COMPANY_A, post(COMMIT).contentType(MediaType.APPLICATION_JSON)
                .content(commitBody(analysis, "VEHICLES", "AUTO", List.of(2, 3))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(1))
                .andExpect(jsonPath("$.failed").value(1))
                .andExpect(jsonPath("$.rows[1].issues[0].code").value("UNKNOWN_REFERENCE"));
        assertThat(value("SELECT code || '|' || license_plate || '|' || max_weight_override_kg FROM tms.vehicle"
                + " WHERE company_id = '" + COMPANY_A + "'")).isEqualTo("ABC-123|ABC-123|3500.00");

        // The person fixes the refused row inline and re-checks it before importing: nothing is written.
        String fixed = """
                {"target":"VEHICLES","fileHash":"%s","rows":[
                  {"rowNumber":3,"values":{"licensePlate":"BCD-456","vehicleTypeCode":"c2","maxWeightOverrideKg":"10000"}},
                  {"rowNumber":2,"values":{"code":"ABC-123","licensePlate":"ABC-123","vehicleTypeCode":"C2"}}]}"""
                .formatted(JsonPath.<String>read(analysis, "$.fileHash"));
        as(ADMIN_AUTH, COMPANY_A, post("/api/v1/intelligence/import/validate").contentType(MediaType.APPLICATION_JSON)
                .content(fixed))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("VALID"))
                .andExpect(jsonPath("$[0].values.code").value("BCD-456"))
                .andExpect(jsonPath("$[1].status").value("DUPLICATE"));
        assertThat(value("SELECT count(*) FROM tms.vehicle WHERE company_id = '" + COMPANY_A + "'")).isEqualTo("1");
    }

    @Test
    @Order(7)
    @DisplayName("drivers: a full name split in two, the document as code")
    void drivers() throws Exception {
        String csv = """
                Conductor,DNI,Licencia,Vencimiento licencia
                Juan Carlos Pérez Soto,45781236,Q45781236,31/12/2027
                """;
        String analysis = analyze(ADMIN_AUTH, COMPANY_A, "DRIVERS", csv, "AUTO", "false")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].status").value("VALID"))
                .andReturn().getResponse().getContentAsString();
        as(ADMIN_AUTH, COMPANY_A, post(COMMIT).contentType(MediaType.APPLICATION_JSON)
                .content(commitBody(analysis, "DRIVERS", "AUTO", List.of(2))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(1));
        assertThat(value("SELECT code || '|' || first_name || '|' || last_name || '|' || license_expires_on"
                + " FROM tms.driver WHERE company_id = '" + COMPANY_A + "'"))
                .isEqualTo("45781236|Juan Carlos|Pérez Soto|2027-12-31");
    }

    @Test
    @Order(8)
    @DisplayName("orders: through the bulk order import, two lines one order, idempotent by reference")
    void orders() throws Exception {
        String date = SERVICE_DATE.getDayOfMonth() + "/" + SERVICE_DATE.getMonthValue() + "/" + SERVICE_DATE.getYear();
        String csv = """
                Pedido,Origen,Código cliente,Fecha entrega,Ventana,SKU,Cantidad,Unidad
                P-100,CD-NORTE,VN-001,%1$s,08:00-12:00,SKU-1,10,CJ
                P-100,CD-NORTE,VN-001,%1$s,08:00-12:00,SKU-2,5,CJ
                """.formatted(date);
        String analysis = analyze(ADMIN_AUTH, COMPANY_A, "ORDERS", csv, "AUTO", "false")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].status").value("VALID"))
                .andExpect(jsonPath("$.rows[0].values.windowStart").value("08:00"))
                .andReturn().getResponse().getContentAsString();
        String body = commitBody(analysis, "ORDERS", "AUTO", List.of(2, 3));
        as(ADMIN_AUTH, COMPANY_A, post(COMMIT).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(2))
                .andExpect(jsonPath("$.rows[0].reference").exists());
        as(ADMIN_AUTH, COMPANY_A, post(COMMIT).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(0))
                .andExpect(jsonPath("$.skipped").value(2));
        assertThat(value("SELECT count(*) FROM tms.transport_order WHERE company_id = '" + COMPANY_A
                + "' AND external_source = 'SMART_IMPORT' AND external_reference = 'P-100'")).isEqualTo("1");
    }

    // --- helpers ---------------------------------------------------------------------------------

    private ResultActions analyze(UUID auth, UUID company, String target, String csv, String preset, String useAi)
            throws Exception {
        MockMultipartHttpServletRequestBuilder builder = multipart(ANALYZE).file(new MockMultipartFile("file",
                "drivin-export.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8)));
        builder.param("target", target);
        if (preset != null) {
            builder.param("preset", preset);
        }
        if (useAi != null) {
            builder.param("useAi", useAi);
        }
        return as(auth, company, builder);
    }

    /** The commit body the wizard sends: the chosen rows with the values the preview produced. */
    @SuppressWarnings("unchecked")
    private static String commitBody(String analysis, String target, String preset, List<Integer> rowNumbers) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : (List<Map<String, Object>>) JsonPath.read(analysis, "$.rows")) {
            if (rowNumbers.contains(((Number) row.get("rowNumber")).intValue())) {
                rows.add(Map.of("rowNumber", row.get("rowNumber"), "values", row.get("values")));
            }
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("target", target);
        body.put("fileHash", JsonPath.read(analysis, "$.fileHash"));
        body.put("preset", preset);
        body.put("rows", rows);
        return JSON.writeValueAsString(body);
    }

    private ResultActions as(UUID auth, UUID company, AbstractMockHttpServletRequestBuilder<?> builder)
            throws Exception {
        builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwts.validFor(auth));
        builder.header(ApiHeaders.COMPANY_ID, company.toString());
        return mockMvc.perform(builder);
    }

    private static void location(UUID company, String code, String name, String role) {
        String id = value("INSERT INTO tms.location (company_id, code, name) VALUES ('" + company + "', '" + code
                + "', '" + name + "') RETURNING id");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + id + "', '" + role + "')");
    }

    private static void membership(String email, UUID companyId, String roleCode) {
        execute("INSERT INTO tms.membership (app_user_id, organization_id, company_id) SELECT id, '" + ORGANIZATION
                + "', '" + companyId + "' FROM tms.app_user WHERE email = '" + email + "'");
        execute("INSERT INTO tms.membership_role (membership_id, role_id) SELECT m.id, r.id FROM tms.membership m"
                + " JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = '" + email + "' JOIN tms.role r"
                + " ON r.code = '" + roleCode + "' WHERE m.company_id = '" + companyId + "'");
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
