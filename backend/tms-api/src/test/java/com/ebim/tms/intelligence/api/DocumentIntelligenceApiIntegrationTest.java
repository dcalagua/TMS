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
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

/**
 * IA-2 and IA-5 end to end on PostgreSQL: permissions, the company switch, cross-checks against a
 * real trip and carrier, tenant isolation of the context ids, metering, and that reading saves
 * nothing. The model is a scripted {@link AiAssistPort}: no network, no key.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DocumentIntelligenceApiIntegrationTest.Overrides.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DocumentIntelligenceApiIntegrationTest {

    private static final String EXTRACT = "/api/v1/intelligence/documents/extract";
    private static final String DAY = "2026-11-28";
    private static final String CARRIER_RUC = "20123456786";

    private static final UUID ORGANIZATION = UUID.fromString("b2b2b2b2-0000-4000-8000-000000000001");
    private static final UUID COMPANY_A = UUID.fromString("b2b2b2b2-0000-4000-8000-0000000000c1");
    private static final UUID COMPANY_B = UUID.fromString("b2b2b2b2-0000-4000-8000-0000000000c2");
    private static final UUID ADMIN_AUTH = UUID.fromString("b2b2b2b2-0000-4000-8000-0000000000e1");
    private static final UUID VIEWER_AUTH = UUID.fromString("b2b2b2b2-0000-4000-8000-0000000000e2");

    private static final byte[] PDF = "%PDF-1.7\n1 0 obj <<>> endobj\ntrailer\n".getBytes(StandardCharsets.US_ASCII);

    static final List<String> CALLS = new CopyOnWriteArrayList<>();

    private static String jdbcUrl;
    private static String carrierA;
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

        /** A model that reads every guide as plate ABC-123 and every invoice as F001-00012345. */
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
                    if (AiFeatures.ADDRESS_NORMALIZER.equals(request.feature())) {
                        return AiResult.ok("{\"street\":\"Avenida Javier Prado Este\",\"number\":\"4200\","
                                + "\"district\":\"Santiago de Surco\",\"city\":\"Lima\",\"region\":\"Lima\","
                                + "\"country\":\"PE\",\"reference\":\"Frente al Jockey\",\"confidence\":0.9}",
                                "scripted-model", 120, 40);
                    }
                    String instruction = request.content().stream()
                            .filter(AiContent.Text.class::isInstance).map(block -> ((AiContent.Text) block).text())
                            .findFirst().orElse("");
                    if (instruction.contains("remission guide")) {
                        return AiResult.ok("{\"isExpectedDocument\":true,\"fields\":{"
                                + "\"documentNumber\":{\"value\":\"T001-00000123\",\"confidence\":0.96},"
                                + "\"vehiclePlate\":{\"value\":\"ABC-123\",\"confidence\":0.93},"
                                + "\"carrierTaxId\":{\"value\":\"" + CARRIER_RUC + "\",\"confidence\":0.9}},"
                                + "\"notes\":[]}", "scripted-model", 1800, 220);
                    }
                    return AiResult.ok("{\"isExpectedDocument\":true,\"fields\":{"
                            + "\"issuerTaxId\":{\"value\":\"" + CARRIER_RUC + "\",\"confidence\":0.98},"
                            + "\"documentNumber\":{\"value\":\"F001-00012345\",\"confidence\":0.97},"
                            + "\"currency\":{\"value\":\"PEN\",\"confidence\":0.99},"
                            + "\"subtotalAmount\":{\"value\":\"1000.00\",\"confidence\":0.95},"
                            + "\"taxAmount\":{\"value\":\"180.00\",\"confidence\":0.95},"
                            + "\"totalAmount\":{\"value\":\"1180.00\",\"confidence\":0.95}},"
                            + "\"lines\":[{\"description\":\"Flete\",\"shipmentReference\":\"\",\"quantity\":\"1\","
                            + "\"unitAmount\":\"1000.00\",\"lineAmount\":\"1000.00\"}],"
                            + "\"notes\":[\"Sello parcialmente ilegible.\"]}", "scripted-model", 2000, 300);
                }
            };
        }
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_ai_documents_api");
        seed();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    private static void seed() {
        execute("INSERT INTO tms.organization (id, code, name) VALUES ('" + ORGANIZATION + "', 'DOC-ORG', 'Doc Org')");
        execute("INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES ('" + COMPANY_A + "', '"
                + ORGANIZATION + "', 'DOC-A', 'Company A', 'America/Lima'), ('" + COMPANY_B + "', '" + ORGANIZATION
                + "', 'DOC-B', 'Company B', 'America/Lima')");
        execute("INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES ('" + ADMIN_AUTH
                + "', 'doc.admin@example.invalid', 'Doc Admin'), ('" + VIEWER_AUTH
                + "', 'doc.viewer@example.invalid', 'Doc Viewer')");
        membership("doc.admin@example.invalid", COMPANY_A, "COMPANY_ADMIN");
        membership("doc.admin@example.invalid", COMPANY_B, "COMPANY_ADMIN");
        membership("doc.viewer@example.invalid", COMPANY_A, "VIEWER");

        carrierA = idOf("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type, tax_id_value)"
                + " VALUES ('" + COMPANY_A + "', 'CARR-DOC', 'Transportes Andinos SAC', 'RUC', '" + CARRIER_RUC
                + "') RETURNING id");
        String origin = idOf("INSERT INTO tms.location (company_id, code, name) VALUES ('" + COMPANY_A
                + "', 'ORI-DOC', 'Origin') RETURNING id");
        String run = idOf("INSERT INTO tms.planning_run (company_id, plan_number, origin_id, planning_date, status)"
                + " VALUES ('" + COMPANY_A + "', 'PL-DOC', '" + origin + "', '" + DAY + "', 'DRAFT') RETURNING id");
        String vehicleType = idOf("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg,"
                + " max_volume_m3, max_pallets) VALUES ('" + COMPANY_A + "', 'VT-DOC', 'Rigid', 10000, 40, 20)"
                + " RETURNING id");
        String vehicle = idOf("INSERT INTO tms.vehicle (company_id, vehicle_type_id, code, license_plate, carrier_id)"
                + " VALUES ('" + COMPANY_A + "', '" + vehicleType + "', 'VEH-DOC', 'XYZ-789', '" + carrierA
                + "') RETURNING id");
        tripA = idOf("INSERT INTO tms.trip (company_id, planning_run_id, planning_date, trip_number, carrier_id,"
                + " vehicle_id) VALUES ('" + COMPANY_A + "', '" + run + "', '" + DAY + "', 1, '" + carrierA + "', '"
                + vehicle + "') RETURNING id");
    }

    @Test
    @Order(1)
    @DisplayName("AI off for the company: 200, the reason, no fields - and no model call")
    void aiOff() throws Exception {
        mockMvc.perform(upload("INVOICE", PDF, ADMIN_AUTH, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("COMPANY_DISABLED"))
                .andExpect(jsonPath("$.fields").isEmpty())
                .andExpect(jsonPath("$.crossChecks").isEmpty());
        assertThat(CALLS).isEmpty();
    }

    @Test
    @Order(2)
    @DisplayName("an invoice needs settlement.invoice:manage on top of the copilot: a VIEWER is refused")
    void viewerCannotReadInvoices() throws Exception {
        mockMvc.perform(upload("INVOICE", PDF, VIEWER_AUTH, COMPANY_A)).andExpect(status().isForbidden());
        mockMvc.perform(upload("CONTRACT", PDF, ADMIN_AUTH, COMPANY_A)).andExpect(status().isBadRequest());
        mockMvc.perform(upload("INVOICE", "hello".getBytes(StandardCharsets.UTF_8), ADMIN_AUTH, COMPANY_A))
                .andExpect(status().isBadRequest());
        assertThat(CALLS).isEmpty();
    }

    @Test
    @Order(3)
    @DisplayName("AI on: a guide is read and checked against the trip - the plate differs")
    void guideAgainstTrip() throws Exception {
        mockMvc.perform(as(put("/api/v1/intelligence/settings"), ADMIN_AUTH, COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"aiEnabled\":true}"))
                .andExpect(status().isOk());

        mockMvc.perform(upload("REMISSION_GUIDE", PDF, ADMIN_AUTH, COMPANY_A).param("tripId", tripA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("GENERATED"))
                .andExpect(jsonPath("$.fields.vehiclePlate.value").value("ABC-123"))
                .andExpect(jsonPath("$.fields.vehiclePlate.confidence").value(0.93))
                .andExpect(jsonPath("$.crossChecks[?(@.code == 'PLATE_VS_TRIP')].status").value("MISMATCH"))
                .andExpect(jsonPath("$.crossChecks[?(@.code == 'PLATE_VS_TRIP')].tmsValue").value("XYZ-789"))
                .andExpect(jsonPath("$.crossChecks[?(@.code == 'CARRIER_VS_TRIP')].status").value("MATCH"))
                .andExpect(jsonPath("$.crossChecks[?(@.code == 'REGISTERED_DOCUMENT')].status").value("NOT_FOUND"));
        assertThat(CALLS).containsExactly(AiFeatures.DOCUMENT_READER);
        assertThat(count("SELECT count(*) FROM tms.ai_usage WHERE feature = 'DOCUMENT_READER' AND company_id = '"
                + COMPANY_A + "'")).isEqualTo(1);
    }

    @Test
    @Order(4)
    @DisplayName("another tenant's trip is 404 before any token is spent, even for an administrator there")
    void foreignTripIsNotFound() throws Exception {
        mockMvc.perform(as(put("/api/v1/intelligence/settings"), ADMIN_AUTH, COMPANY_B)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"aiEnabled\":true}"))
                .andExpect(status().isOk());
        int before = CALLS.size();
        mockMvc.perform(upload("REMISSION_GUIDE", PDF, ADMIN_AUTH, COMPANY_B).param("tripId", tripA))
                .andExpect(status().isNotFound());
        assertThat(CALLS).hasSize(before);
        assertThat(count("SELECT count(*) FROM tms.ai_usage WHERE company_id = '" + COMPANY_B + "'")).isZero();
    }

    @Test
    @Order(5)
    @DisplayName("an invoice is read, its RUC finds the carrier, its arithmetic holds - and nothing is saved")
    void invoiceSuggestsCarrierAndSavesNothing() throws Exception {
        mockMvc.perform(upload("INVOICE", PDF, ADMIN_AUTH, COMPANY_A).param("carrierId", carrierA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("GENERATED"))
                .andExpect(jsonPath("$.suggestedCarrierId").value(carrierA))
                .andExpect(jsonPath("$.suggestedCarrierName").value("Transportes Andinos SAC"))
                .andExpect(jsonPath("$.lines[0].lineAmount").value(1000.00))
                .andExpect(jsonPath("$.notes[0]").value("Sello parcialmente ilegible."))
                .andExpect(jsonPath("$.crossChecks[?(@.code == 'TAX_ID_CHECK_DIGIT')].status").value("MATCH"))
                .andExpect(jsonPath("$.crossChecks[?(@.code == 'ISSUER_VS_SELECTED_CARRIER')].status").value("MATCH"))
                .andExpect(jsonPath("$.crossChecks[?(@.code == 'BREAKDOWN_ADDS_UP')].status").value("MATCH"));
        assertThat(count("SELECT count(*) FROM tms.carrier_invoice")).isZero();

        // The same document again is served from the cache: no second call, no second ledger row.
        int before = CALLS.size();
        mockMvc.perform(upload("INVOICE", PDF, ADMIN_AUTH, COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiCached").value(true));
        assertThat(CALLS).hasSize(before);
    }

    @Test
    @Order(6)
    @DisplayName("IA-5: an address is normalised; with geocoding off the preview says so and keeps the parts")
    void addressNormalisation() throws Exception {
        String body = "{\"address\":\"Av. Javier Prado E. 4200 - Surco (frente al Jockey)\",\"country\":\"PE\"}";
        mockMvc.perform(as(post("/api/v1/intelligence/addresses/normalize"), ADMIN_AUTH, COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("GENERATED"))
                .andExpect(jsonPath("$.district").value("Santiago de Surco"))
                .andExpect(jsonPath("$.reference").value("Frente al Jockey"))
                .andExpect(jsonPath("$.normalizedLine").value("Avenida Javier Prado Este 4200, Santiago de Surco, Lima"));
        mockMvc.perform(as(post("/api/v1/intelligence/addresses/geocode-preview"), ADMIN_AUTH, COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.preview.available").value(false))
                .andExpect(jsonPath("$.usedNormalized").value(false))
                .andExpect(jsonPath("$.normalization.street").value("Avenida Javier Prado Este"));
        mockMvc.perform(as(post("/api/v1/intelligence/addresses/normalize"), VIEWER_AUTH, COMPANY_A)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
    }

    // --- helpers -------------------------------------------------------------------------------

    private static MockMultipartHttpServletRequestBuilder upload(String type, byte[] bytes, UUID authUser,
            UUID companyId) {
        MockMultipartHttpServletRequestBuilder request = multipart(EXTRACT)
                .file(new MockMultipartFile("file", "documento.pdf", "application/pdf", bytes));
        request.param("documentType", type);
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwts.validFor(authUser))
                .header(ApiHeaders.COMPANY_ID, companyId.toString());
        return request;
    }

    private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, UUID authUser,
            UUID companyId) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwts.validFor(authUser))
                .header(ApiHeaders.COMPANY_ID, companyId.toString());
    }

    private static void membership(String email, UUID companyId, String roleCode) {
        execute("INSERT INTO tms.membership (app_user_id, organization_id, company_id) SELECT id, '" + ORGANIZATION
                + "', '" + companyId + "' FROM tms.app_user WHERE email = '" + email + "'");
        execute("INSERT INTO tms.membership_role (membership_id, role_id) SELECT m.id, r.id FROM tms.membership m"
                + " JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = '" + email + "' JOIN tms.role r"
                + " ON r.code = '" + roleCode + "' WHERE m.company_id = '" + companyId + "'");
    }

    private static long count(String sql) {
        try (Connection connection = PostgresTestDatabase.connect(jdbcUrl);
                Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getLong(1);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not count", failed);
        }
    }

    private static String idOf(String sql) {
        try (Connection connection = PostgresTestDatabase.connect(jdbcUrl);
                Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getString(1);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not seed " + sql, failed);
        }
    }

    private static void execute(String sql) {
        try (Connection connection = PostgresTestDatabase.connect(jdbcUrl);
                Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not seed " + sql, failed);
        }
    }
}
