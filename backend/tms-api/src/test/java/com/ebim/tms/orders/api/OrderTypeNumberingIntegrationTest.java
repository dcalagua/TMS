package com.ebim.tms.orders.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.planning.application.OriginShipmentNumberingService;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.TestJwts;
import com.jayway.jsonpath.JsonPath;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * V94 (ADR-042) on a real PostgreSQL: order types decide the order prefix (known, unknown, absent),
 * they are tenant-scoped, and an origin's own shipment counter hands out distinct consecutive numbers
 * under concurrency.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(OrderTypeNumberingIntegrationTest.JwtDecoderOverride.class)
class OrderTypeNumberingIntegrationTest {

    private static final UUID ORGANIZATION = UUID.fromString("94949494-0000-4000-8000-000000000001");
    private static final UUID COMPANY_A = UUID.fromString("94949494-0000-4000-8000-0000000000c1");
    private static final UUID COMPANY_B = UUID.fromString("94949494-0000-4000-8000-0000000000c2");
    private static final UUID ADMIN_AUTH = UUID.fromString("94949494-0000-4000-8000-0000000000e1");

    private static String jdbcUrl;
    private static String originA;
    private static String destinationA;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OriginShipmentNumberingService numbering;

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
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_order_type_numbering");
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%s', 'OTN-ORG', 'OTN Organization');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%s', '%s', 'OTN-A', 'Company A', 'America/Lima'),
                    ('%s', '%s', 'OTN-B', 'Company B', 'America/Lima');
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES
                    ('%s', 'otn.admin@example.invalid', 'OTN Admin');
                """.formatted(ORGANIZATION, COMPANY_A, ORGANIZATION, COMPANY_B, ORGANIZATION, ADMIN_AUTH));
        membership(COMPANY_A);
        membership(COMPANY_B);
        originA = insertLocation(COMPANY_A, "CD-CALLAO", "ORIGIN");
        destinationA = insertLocation(COMPANY_A, "CLI-01", "DESTINATION");
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    private static void membership(UUID companyId) {
        execute("""
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%s', '%s' FROM tms.app_user WHERE email = 'otn.admin@example.invalid';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = 'otn.admin@example.invalid'
                JOIN tms.role r ON r.code = 'COMPANY_ADMIN'
                WHERE m.company_id = '%s';
                """.formatted(ORGANIZATION, companyId, companyId));
    }

    private static String insertLocation(UUID companyId, String code, String role) {
        String id = queryOne("INSERT INTO tms.location (company_id, code, name) VALUES ('" + companyId + "', '"
                + code + "', '" + code + "') RETURNING id");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + id + "', '" + role + "')");
        return id;
    }

    private static String queryOne(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl);
                var statement = connection.createStatement();
                var resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getString(1);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not query the fixture", failed);
        }
    }

    private static void execute(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl);
                var statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not seed the fixture", failed);
        }
    }

    @BeforeEach
    void mintToken() {
        adminToken = TestJwts.validFor(ADMIN_AUTH);
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder builder, UUID companyId) {
        return builder.header("Authorization", "Bearer " + adminToken)
                .header(ApiHeaders.COMPANY_ID, companyId.toString())
                .contentType(MediaType.APPLICATION_JSON);
    }

    private String order(String orderType) {
        return """
                {"originId":"%s","destinationId":"%s","serviceDate":"2026-12-01","priority":"NORMAL",
                 "orderType":%s,"lines":[{"materialCode":"M1","materialDescription":"M1","quantity":1,"uom":"EA",
                 "unitWeightKg":10,"unitVolumeM3":0.1,"palletQuantity":0}]}
                """.formatted(originA, destinationA, orderType == null ? "null" : "\"" + orderType + "\"");
    }

    @Test
    @DisplayName("an order that names a type is numbered with the type's prefix; none keeps the company's; unknown is refused")
    void orderTypeDecidesThePrefix() throws Exception {
        String created = mockMvc.perform(as(post("/api/v1/masterdata/order-types"), COMPANY_A)
                        .content("{\"code\":\"pv\",\"name\":\"Pedido de venta\",\"numberPrefix\":\"PV-\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("PV"))
                .andReturn().getResponse().getContentAsString();
        String typeId = JsonPath.read(created, "$.id");

        String typed = mockMvc.perform(as(post("/api/v1/orders"), COMPANY_A).content(order("PV")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderTypeId").value(typeId))
                .andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(typed, "$.orderNumber")).matches("PV-\\d{8}");

        String untyped = mockMvc.perform(as(post("/api/v1/orders"), COMPANY_A).content(order(null)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(untyped, "$.orderNumber")).matches("TO-\\d{8}");

        mockMvc.perform(as(post("/api/v1/orders"), COMPANY_A).content(order("XX")))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("order types are the company's own")
    void orderTypesAreTenantScoped() throws Exception {
        mockMvc.perform(as(post("/api/v1/masterdata/order-types"), COMPANY_A)
                        .content("{\"code\":\"TR\",\"name\":\"Traslado\",\"numberPrefix\":\"TR-\"}"))
                .andExpect(status().isCreated());

        String listB = mockMvc.perform(as(get("/api/v1/masterdata/order-types"), COMPANY_B))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> codes = JsonPath.read(listB, "$[*].code");
        assertThat(codes).doesNotContain("TR");
    }

    @Test
    @DisplayName("an origin's own counter hands out distinct consecutive numbers under concurrency")
    void originCounterIsConcurrencySafe() throws Exception {
        mockMvc.perform(as(put("/api/v1/planning/origin-shipment-numbering/" + originA), COMPANY_A)
                        .content("{\"prefix\":\"cal-\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.prefix").value("CAL-"))
                .andExpect(jsonPath("$.nextNumber").value("CAL-00000001"));

        UUID origin = UUID.fromString(originA);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            Callable<Optional<String>> draw = () -> numbering.nextNumber(COMPANY_A, origin);
            List<Future<Optional<String>>> futures = pool.invokeAll(List.of(draw, draw, draw, draw));
            List<String> numbers = new java.util.ArrayList<>();
            for (Future<Optional<String>> future : futures) {
                numbers.add(future.get().orElseThrow());
            }
            assertThat(numbers).containsExactlyInAnyOrder("CAL-00000001", "CAL-00000002", "CAL-00000003",
                    "CAL-00000004");
        } finally {
            pool.shutdownNow();
        }

        // An origin without its own numbering keeps the company's.
        assertThat(numbering.nextNumber(COMPANY_A, UUID.fromString(destinationA))).isEmpty();
        // The company prefix cannot be reused by an origin.
        mockMvc.perform(as(put("/api/v1/planning/origin-shipment-numbering/" + originA), COMPANY_A)
                        .content("{\"prefix\":\"SH-\"}"))
                .andExpect(status().isBadRequest());
    }
}
