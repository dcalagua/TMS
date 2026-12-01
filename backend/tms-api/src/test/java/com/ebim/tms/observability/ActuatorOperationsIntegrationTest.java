package com.ebim.tms.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.shared.observability.OperationalGaugeSampler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The operational surface of a running API, against a migrated PostGIS (E4, release engineering):
 * the probes a platform reads, the metrics a scraper reads, and who may read them.
 *
 * <ul>
 *   <li>liveness and readiness answer anonymously, and readiness is UP with the database, the role
 *       check and Flyway all done;</li>
 *   <li>{@code /actuator/prometheus} is closed to everybody without the scrape token - with the same
 *       404 for no token, a wrong one and a user JWT's shape - and open with it;</li>
 *   <li>the scrape carries the outbox and GPS gauges once sampled, tagged with the environment, and
 *       no company id anywhere;</li>
 *   <li>{@code /actuator/info} still needs a signed-in user.</li>
 * </ul>
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest(properties = {
    "management.endpoints.web.exposure.include=health,info,metrics,prometheus",
    "tms.observability.scrape-token=" + ActuatorOperationsIntegrationTest.TOKEN,
    "tms.observability.environment=it",
    "management.metrics.tags.environment=it",
    // The test drives the sampler itself; the timer must not race it.
    "tms.observability.gauges.initial-delay=1h"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ActuatorOperationsIntegrationTest {

    static final String TOKEN = "it-scrape-token-0123456789abcdefghijklmnop";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OperationalGaugeSampler sampler;

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        String jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_actuator_ops");
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    @Test
    @DisplayName("liveness and readiness answer UP anonymously; readiness includes the database")
    void probesAreUp() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                // show-details: never - a probe learns UP or DOWN and nothing about the components.
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    @DisplayName("the Prometheus scrape is a 404 without the token, with a wrong one, and with a JWT-shaped one")
    void scrapeIsClosedWithoutTheToken() throws Exception {
        mockMvc.perform(get("/actuator/prometheus")).andExpect(status().isNotFound());
        mockMvc.perform(get("/actuator/prometheus")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN.substring(1) + "x"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/actuator/prometheus")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer eyJhbGciOiJFUzI1NiJ9.e30.c2ln"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/actuator/prometheus").header(HttpHeaders.AUTHORIZATION, "Basic " + TOKEN))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("with the token the scrape publishes the outbox and GPS gauges, tagged, and no company id")
    void scrapePublishesTheOperationalGauges() throws Exception {
        sampler.sampleAll();

        String body = mockMvc.perform(get("/actuator/prometheus")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(body)
                .contains("tms_outbox_pending{")
                .contains("outbox=\"webhook\"")
                .contains("outbox=\"customer_notification\"")
                .contains("outbox=\"driver_push\"")
                .contains("tms_outbox_lag")
                .contains("tms_gps_circuits_open")
                .contains("environment=\"it\"")
                .contains("application=\"tms-api\"")
                .contains("hikaricp_connections_max")
                .doesNotContain("company_id")
                .doesNotContain("companyId");
    }

    @Test
    @DisplayName("the token opens the scrape and nothing else: /actuator/info and /actuator/metrics stay behind a user")
    void tokenOpensOnlyTheScrape() throws Exception {
        mockMvc.perform(get("/actuator/info").header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/metrics").header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isUnauthorized());
    }
}
