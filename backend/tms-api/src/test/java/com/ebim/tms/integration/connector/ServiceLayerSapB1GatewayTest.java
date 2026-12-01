package com.ebim.tms.integration.connector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ebim.tms.integration.application.WebhookProperties;
import com.ebim.tms.integration.application.WebhookTargetPolicy;
import com.ebim.tms.integration.connector.application.SapB1Gateway;
import com.ebim.tms.integration.connector.infrastructure.ServiceLayerSapB1Gateway;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * The Service Layer client against a local stub B1 (V92): login with the session cookies, paging that follows
 * Service Layer's unencoded {@code nextLink}, an expired session renewed once, logout, a refused login, the
 * SSRF rule (loopback refused even when private networks are admitted for SAP B1), and TLS: a self-signed
 * certificate is refused unless its SHA-256 is pinned, and a wrong pin is refused.
 */
class ServiceLayerSapB1GatewayTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    private StubSapB1Server b1;

    @BeforeEach
    void start() throws IOException {
        b1 = new StubSapB1Server();
        b1.load(fixture());
    }

    @AfterEach
    void stop() {
        b1.close();
    }

    static tools.jackson.databind.JsonNode fixture() throws IOException {
        try (InputStream in = ServiceLayerSapB1GatewayTest.class.getResourceAsStream("/connectors/sapb1-orders-page.json")) {
            return JSON.readTree(in);
        }
    }

    private static ServiceLayerSapB1Gateway gateway(boolean allowLocalForTests, boolean allowPrivateNetworkForB1) {
        WebhookProperties properties = new WebhookProperties(null, null, null, null, null, null, null, null,
                allowLocalForTests, allowLocalForTests);
        return new ServiceLayerSapB1Gateway(JSON, new WebhookTargetPolicy(properties), allowPrivateNetworkForB1,
                Duration.ofSeconds(5));
    }

    private SapB1Gateway.Endpoint endpoint(String pin) {
        return new SapB1Gateway.Endpoint(b1.baseUrl(), StubSapB1Server.COMPANY_DB, StubSapB1Server.USER, pin);
    }

    @Test
    @DisplayName("login sends B1SESSION and ROUTEID back, pages follow nextLink, logout closes the session")
    void logsInPagesAndLogsOut() {
        ServiceLayerSapB1Gateway gateway = gateway(true, false);
        SapB1Gateway.Session session = gateway.login(endpoint(null), StubSapB1Server.PASSWORD);
        assertThat(session.toString()).doesNotContain(StubSapB1Server.PASSWORD).doesNotContain(session.cookie());

        SapB1Gateway.Page first = gateway.page(session,
                "Orders?$select=DocEntry,DocNum&$filter=DocumentStatus eq 'bost_Open'&$orderby=DocEntry asc", 1);
        assertThat(first.rows()).hasSize(1);
        assertThat(first.rows().get(0).get("DocEntry").asInt()).isEqualTo(15);
        assertThat(first.nextLink()).contains("$skip=1").contains(" "); // unencoded, as Service Layer sends it

        SapB1Gateway.Page second = gateway.page(session, first.nextLink(), 1);
        assertThat(second.rows()).hasSize(1);
        assertThat(second.rows().get(0).get("DocEntry").asInt()).isEqualTo(16);
        assertThat(second.nextLink()).isNull();
        assertThat(b1.cookies).allSatisfy(cookie -> assertThat(cookie).contains("B1SESSION=").contains("ROUTEID=.node1"));

        assertThat(gateway.count(session, "Orders/$count?$filter=DocumentStatus eq 'bost_Open'")).isEqualTo(2);
        assertThat(gateway.get(session, "Orders(15)?$select=Comments").get("Comments").asString())
                .isEqualTo("Entregar por la puerta de servicio.");
        gateway.patch(session, "Orders(16)", Map.of("U_TMS_TRACKING", "https://tms.example.test/t/abc"));
        assertThat(b1.patches).containsExactly("16|{\"U_TMS_TRACKING\":\"https://tms.example.test/t/abc\"}");

        gateway.logout(session);
        assertThat(b1.logins.get()).isEqualTo(1);
        assertThat(b1.logouts.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("an expired session (401) is renewed once and the call repeated")
    void renewsAnExpiredSession() {
        ServiceLayerSapB1Gateway gateway = gateway(true, false);
        SapB1Gateway.Session session = gateway.login(endpoint(null), StubSapB1Server.PASSWORD);
        String before = session.cookie();
        b1.expireSessions();

        assertThat(gateway.page(session, "Orders?$filter=DocumentStatus eq 'bost_Open'", 10).rows()).hasSize(2);
        assertThat(b1.logins.get()).isEqualTo(2);
        assertThat(session.cookie()).isNotEqualTo(before);
    }

    @Test
    @DisplayName("a wrong password is refused with a message a person can act on")
    void refusedLogin() {
        ServiceLayerSapB1Gateway gateway = gateway(true, false);
        assertThatThrownBy(() -> gateway.login(endpoint(null), "not-the-password"))
                .isInstanceOf(SapB1Gateway.SapB1Exception.class)
                .hasMessageContaining("rechazó la base, el usuario o la contraseña")
                .hasMessageNotContaining("not-the-password");
    }

    @Test
    @DisplayName("SSRF: loopback is refused, and admitting private networks for SAP B1 does not admit loopback")
    void privateNetworkPolicy() {
        assertThatThrownBy(() -> gateway(false, false).login(endpoint(null), StubSapB1Server.PASSWORD))
                .isInstanceOf(SapB1Gateway.SapB1Exception.class)
                .hasMessageContaining("no está permitida");
        assertThatThrownBy(() -> gateway(false, true).login(endpoint(null), StubSapB1Server.PASSWORD))
                .isInstanceOf(SapB1Gateway.SapB1Exception.class)
                .hasMessageContaining("no está permitida");
        assertThat(b1.logins.get()).isZero();
    }

    @Test
    @DisplayName("TLS: a self-signed Service Layer is refused, trusted when its SHA-256 is pinned, refused on a wrong pin")
    void pinnedCertificate() throws IOException {
        SelfSignedTls tls = SelfSignedTls.generate();
        try (StubSapB1Server secure = new StubSapB1Server(tls.serverContext)) {
            ServiceLayerSapB1Gateway gateway = gateway(true, false);
            SapB1Gateway.Endpoint unpinned = new SapB1Gateway.Endpoint(secure.baseUrl(), StubSapB1Server.COMPANY_DB,
                    StubSapB1Server.USER, null);
            assertThatThrownBy(() -> gateway.login(unpinned, StubSapB1Server.PASSWORD))
                    .isInstanceOf(SapB1Gateway.SapB1Exception.class)
                    .hasMessageContaining("no es de confianza");

            SapB1Gateway.Endpoint pinned = new SapB1Gateway.Endpoint(secure.baseUrl(), StubSapB1Server.COMPANY_DB,
                    StubSapB1Server.USER, tls.sha256);
            SapB1Gateway.Session session = gateway.login(pinned, StubSapB1Server.PASSWORD);
            assertThat(session.cookie()).startsWith("B1SESSION=");
            gateway.logout(session);

            String wrong = "0".repeat(64);
            SapB1Gateway.Endpoint mispinned = new SapB1Gateway.Endpoint(secure.baseUrl(), StubSapB1Server.COMPANY_DB,
                    StubSapB1Server.USER, wrong);
            assertThatThrownBy(() -> gateway.login(mispinned, StubSapB1Server.PASSWORD))
                    .isInstanceOf(SapB1Gateway.SapB1Exception.class)
                    .hasMessageContaining("no coincide con la huella");
            assertThat(secure.logins.get()).isEqualTo(1);
        }
    }
}
