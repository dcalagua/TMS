package com.ebim.tms.intelligence.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.intelligence.application.AiAssistPort;
import com.ebim.tms.intelligence.application.AiAvailability;
import com.ebim.tms.intelligence.application.AiConversationRequest;
import com.ebim.tms.intelligence.application.AiMessage;
import com.ebim.tms.intelligence.application.AiRequest;
import com.ebim.tms.intelligence.application.AiResult;
import com.ebim.tms.intelligence.application.AiToolCall;
import com.ebim.tms.intelligence.application.AiTurn;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.TestJwts;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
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
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * «Pregúntale al TMS» end to end on PostgreSQL (ADR-035 addendum): the security chain, the company
 * switch, a real tool reading through {@code OrderService} under the request's tenant (and RLS), one
 * ledger row per turn, and tenant isolation. The model is a scripted {@link AiAssistPort} that asks
 * for {@code order_lookup} and then echoes what the tool returned - so whatever leaks into the tool
 * result would show up in the answer.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(AskTmsApiIntegrationTest.Overrides.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AskTmsApiIntegrationTest {

    private static final String ASK = "/api/v1/intelligence/ask";
    private static final String SETTINGS = "/api/v1/intelligence/settings";

    private static final UUID ORGANIZATION = UUID.fromString("a2a2a2a2-0000-4000-8000-000000000001");
    private static final UUID COMPANY_A = UUID.fromString("a2a2a2a2-0000-4000-8000-0000000000c1");
    private static final UUID COMPANY_B = UUID.fromString("a2a2a2a2-0000-4000-8000-0000000000c2");
    private static final UUID ADMIN_AUTH = UUID.fromString("a2a2a2a2-0000-4000-8000-0000000000e1");
    private static final UUID NO_ROLE_AUTH = UUID.fromString("a2a2a2a2-0000-4000-8000-0000000000e2");

    /** Every conversation turn the scripted model was sent. */
    static final List<AiConversationRequest> TURNS = new CopyOnWriteArrayList<>();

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

        /** Turn 1: look the orders up. Turn 2: answer with exactly what the tool returned. */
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
                    return AiResult.disabled("NOT_USED");
                }

                @Override
                public AiTurn converse(AiConversationRequest request) {
                    TURNS.add(request);
                    AiMessage last = request.messages().get(request.messages().size() - 1);
                    if (last instanceof AiMessage.ToolResults results) {
                        return AiTurn.answer("Leído: " + results.results().get(0).content(), "scripted-model", 400,
                                60);
                    }
                    return AiTurn.toolUse(List.of(new AiToolCall("toolu_1", "order_lookup",
                            Map.of("orderNumber", "ORD-ASK"))), "opaque-turn", "scripted-model", 300, 40);
                }
            };
        }
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_ask_tms_api");
        seed();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    private static void seed() {
        execute("INSERT INTO tms.organization (id, code, name) VALUES ('" + ORGANIZATION + "', 'ASK-ORG', 'Ask Org')");
        execute("INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES ('" + COMPANY_A + "', '"
                + ORGANIZATION + "', 'ASK-A', 'Company A', 'America/Lima'), ('" + COMPANY_B + "', '" + ORGANIZATION
                + "', 'ASK-B', 'Company B', 'America/Lima')");
        execute("INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES ('" + ADMIN_AUTH
                + "', 'ask.admin@example.invalid', 'Ask Admin'), ('" + NO_ROLE_AUTH
                + "', 'ask.norole@example.invalid', 'No Role')");
        membership("ask.admin@example.invalid", COMPANY_A, "COMPANY_ADMIN");
        membership("ask.admin@example.invalid", COMPANY_B, "COMPANY_ADMIN");
        execute("INSERT INTO tms.membership (app_user_id, organization_id, company_id) SELECT id, '" + ORGANIZATION
                + "', '" + COMPANY_A + "' FROM tms.app_user WHERE email = 'ask.norole@example.invalid'");
        order(COMPANY_A, "A", "ORD-ASK-A1");
        order(COMPANY_B, "B", "ORD-ASK-B1");
    }

    private static void order(UUID company, String suffix, String number) {
        String origin = idOf("INSERT INTO tms.location (company_id, code, name) VALUES ('" + company + "', 'ORI-"
                + suffix + "', 'Origin " + suffix + "') RETURNING id");
        String destination = idOf("INSERT INTO tms.location (company_id, code, name) VALUES ('" + company + "', 'DST-"
                + suffix + "', 'Destination " + suffix + "') RETURNING id");
        execute("INSERT INTO tms.transport_order (company_id, order_number, origin_id, destination_id, service_date,"
                + " total_volume_m3) VALUES ('" + company + "', '" + number + "', '" + origin + "', '" + destination
                + "', '2026-11-30', 2.5)");
    }

    @Test
    @Order(1)
    @DisplayName("AI off for the company: COMPANY_DISABLED, no model turn, nothing metered")
    void disabled() throws Exception {
        mockMvc.perform(ask(ADMIN_AUTH, COMPANY_A, "{\"question\":\"¿En qué estado está ORD-ASK?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("COMPANY_DISABLED"))
                .andExpect(jsonPath("$.answer").doesNotExist())
                .andExpect(jsonPath("$.toolsUsed").isEmpty());
        assertThat(TURNS).isEmpty();
        assertThat(count("SELECT count(*) FROM tms.ai_usage")).isZero();
    }

    @Test
    @Order(2)
    @DisplayName("AI on: the tool reads company A's orders only; one ledger row per turn; deep link from code")
    void answeredForCompanyA() throws Exception {
        switchOn(COMPANY_A);

        mockMvc.perform(ask(ADMIN_AUTH, COMPANY_A, "{\"question\":\"¿En qué estado está ORD-ASK?\",\"history\":["
                        + "{\"role\":\"user\",\"content\":\"Hola\"},{\"role\":\"assistant\",\"content\":\"Hola, ¿en qué"
                        + " ayudo?\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("GENERATED"))
                .andExpect(jsonPath("$.aiModel").value("scripted-model"))
                .andExpect(jsonPath("$.toolsUsed[0].name").value("order_lookup"))
                .andExpect(jsonPath("$.toolsUsed[0].params.orderNumber").value("ORD-ASK"))
                .andExpect(jsonPath("$.toolsUsed[0].rowCount").value(1))
                .andExpect(jsonPath("$.links[0].path").value("/orders?orderNumber=ORD-ASK"))
                .andExpect(result -> assertThat(result.getResponse().getContentAsString())
                        .contains("ORD-ASK-A1").doesNotContain("ORD-ASK-B1"));

        assertThat(TURNS).hasSize(2);
        // The history came first, the tool definitions only of the families the admin may read.
        assertThat(TURNS.get(0).messages()).hasSize(3);
        assertThat(TURNS.get(0).tools()).extracting(tool -> tool.name()).contains("order_lookup", "trips_status");
        assertThat(count("SELECT count(*) FROM tms.ai_usage WHERE feature = 'ASK_TMS' AND company_id = '" + COMPANY_A
                + "'")).isEqualTo(2);
        assertThat(count("SELECT coalesce(sum(input_tokens + output_tokens), 0) FROM tms.ai_usage WHERE company_id = '"
                + COMPANY_A + "'")).isEqualTo(800);
    }

    @Test
    @Order(3)
    @DisplayName("tenant isolation: the same question in company B reads B's orders, never A's")
    void companyBIsolated() throws Exception {
        TURNS.clear();
        mockMvc.perform(ask(ADMIN_AUTH, COMPANY_B, "{\"question\":\"¿Y ORD-ASK?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("COMPANY_DISABLED"));
        assertThat(TURNS).isEmpty();

        switchOn(COMPANY_B);
        mockMvc.perform(ask(ADMIN_AUTH, COMPANY_B, "{\"question\":\"¿Y ORD-ASK?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiStatus").value("GENERATED"))
                .andExpect(result -> assertThat(result.getResponse().getContentAsString())
                        .contains("ORD-ASK-B1").doesNotContain("ORD-ASK-A1"));
        assertThat(count("SELECT count(*) FROM tms.ai_usage WHERE company_id = '" + COMPANY_B + "'")).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM tms.ai_usage WHERE company_id = '" + COMPANY_A + "'")).isEqualTo(2);
    }

    @Test
    @Order(4)
    @DisplayName("guards: no copilot permission is 403; a blank question or an oversized history is 400")
    void guards() throws Exception {
        mockMvc.perform(ask(NO_ROLE_AUTH, COMPANY_A, "{\"question\":\"x\"}")).andExpect(status().isForbidden());
        mockMvc.perform(ask(ADMIN_AUTH, COMPANY_A, "{\"question\":\"  \"}")).andExpect(status().isBadRequest());
        StringBuilder history = new StringBuilder();
        for (int i = 0; i < 13; i++) {
            history.append(i == 0 ? "" : ",").append("{\"role\":\"user\",\"content\":\"q").append(i).append("\"}");
        }
        mockMvc.perform(ask(ADMIN_AUTH, COMPANY_A, "{\"question\":\"x\",\"history\":[" + history + "]}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(ASK).header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwts.validFor(ADMIN_AUTH))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"x\"}"))
                .andExpect(status().isBadRequest());
    }

    // --- helpers -------------------------------------------------------------------------------

    private void switchOn(UUID company) throws Exception {
        mockMvc.perform(as(put(SETTINGS), ADMIN_AUTH, company)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"aiEnabled\":true}"))
                .andExpect(status().isOk());
    }

    private static MockHttpServletRequestBuilder ask(UUID authUser, UUID companyId, String body) {
        return as(post(ASK), authUser, companyId).contentType(MediaType.APPLICATION_JSON).content(body);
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
