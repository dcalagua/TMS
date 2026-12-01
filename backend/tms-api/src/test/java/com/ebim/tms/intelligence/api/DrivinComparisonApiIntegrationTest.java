package com.ebim.tms.intelligence.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.TestJwts;
import com.jayway.jsonpath.JsonPath;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.UUID;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

/**
 * «Comparador Drivin vs EBIM» end to end on PostgreSQL with the demo export: the planner's permissions
 * admit it, another company's header is refused, and nothing is written - no order, no trip, no
 * planning run and no routing cache row.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DrivinComparisonApiIntegrationTest.Overrides.class)
class DrivinComparisonApiIntegrationTest {

    private static final String COMPARE = "/api/v1/planning/drivin-comparison";
    private static final Path SAMPLE = Path.of("../../docs/demo/valle-norte-samples/drivin-export-rutas.xlsx");

    private static final UUID ORGANIZATION = UUID.fromString("92929292-0000-4000-8000-000000000001");
    private static final UUID COMPANY_A = UUID.fromString("92929292-0000-4000-8000-0000000000c1");
    private static final UUID COMPANY_B = UUID.fromString("92929292-0000-4000-8000-0000000000c2");
    private static final UUID PLANNER_AUTH = UUID.fromString("92929292-0000-4000-8000-0000000000e1");

    private static String jdbcUrl;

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
    static void properties(DynamicPropertyRegistry registry) {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_drivin_comparison");
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%1$s', 'DVC-ORG', 'Drivin Comparison Org');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%2$s', '%1$s', 'DVC-A', 'Grupo Valle Norte', 'America/Lima'),
                    ('%3$s', '%1$s', 'DVC-B', 'Otra empresa', 'America/Lima');
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES
                    ('%4$s', 'dvc.planner@example.invalid', 'Planner');
                """.formatted(ORGANIZATION, COMPANY_A, COMPANY_B, PLANNER_AUTH));
        execute("INSERT INTO tms.membership (app_user_id, organization_id, company_id) SELECT id, '" + ORGANIZATION
                + "', '" + COMPANY_A + "' FROM tms.app_user WHERE email = 'dvc.planner@example.invalid'");
        execute("INSERT INTO tms.membership_role (membership_id, role_id) SELECT m.id, r.id FROM tms.membership m"
                + " JOIN tms.role r ON r.code = 'COMPANY_ADMIN' WHERE m.company_id = '" + COMPANY_A + "'");
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    @Test
    @DisplayName("the demo export: both plans on one ruler, EBIM drives less with fewer trucks, nothing is written")
    void comparesWithoutWriting() throws Exception {
        String before = counts();

        String body = compare(COMPANY_A)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rowsRead").value(80))
                .andExpect(jsonPath("$.excludedStops.length()").value(2))
                .andExpect(jsonPath("$.drivin.stops").value(78))
                .andExpect(jsonPath("$.ebim.stops").value(78))
                .andExpect(jsonPath("$.ebim.unplannedStops").value(0))
                .andExpect(jsonPath("$.drivin.vehiclesUsed").value(7))
                .andExpect(jsonPath("$.engine").value("OPTIMIZED_VRP_V1"))
                .andExpect(jsonPath("$.depotSource").value("FILE"))
                .andExpect(jsonPath("$.mapping[?(@.field == 'ROUTE')].column").value("Ruta"))
                .andReturn().getResponse().getContentAsString();

        double drivinKm = ((Number) JsonPath.read(body, "$.drivin.km")).doubleValue();
        double ebimKm = ((Number) JsonPath.read(body, "$.ebim.km")).doubleValue();
        int ebimVehicles = JsonPath.read(body, "$.ebim.vehiclesUsed");
        assertThat(ebimKm).isLessThan(drivinKm);
        assertThat(ebimVehicles).isLessThan(7);
        assertThat(counts()).isEqualTo(before);
    }

    @Test
    @DisplayName("a company the caller is not a member of is refused")
    void otherCompanyIsRefused() throws Exception {
        compare(COMPANY_B).andExpect(status().isForbidden());
    }

    private ResultActions compare(UUID company) throws Exception {
        MockMultipartHttpServletRequestBuilder builder = multipart(COMPARE).file(new MockMultipartFile("file",
                "drivin-export-rutas.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                Files.readAllBytes(SAMPLE)));
        builder.param("costPerKm", "3.50");
        builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwts.validFor(PLANNER_AUTH));
        builder.header(ApiHeaders.COMPANY_ID, company.toString());
        return mockMvc.perform(builder);
    }

    private static String counts() {
        return value("SELECT (SELECT count(*) FROM tms.transport_order) || '|' || (SELECT count(*) FROM tms.trip)"
                + " || '|' || (SELECT count(*) FROM tms.planning_run) || '|' || (SELECT count(*) FROM tms.travel_estimate)"
                + " || '|' || (SELECT count(*) FROM tms.location)");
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
