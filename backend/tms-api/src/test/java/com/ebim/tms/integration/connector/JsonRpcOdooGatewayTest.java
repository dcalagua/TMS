package com.ebim.tms.integration.connector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ebim.tms.integration.application.WebhookProperties;
import com.ebim.tms.integration.application.WebhookTargetPolicy;
import com.ebim.tms.integration.connector.application.OdooGateway;
import com.ebim.tms.integration.connector.infrastructure.JsonRpcOdooGateway;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * The JSON-RPC client against a local stub Odoo: the login, the reads the poller makes, an Odoo error
 * surfaced with Odoo's own message, and the SSRF rule refusing a private address unless the deployment
 * allows it.
 */
class JsonRpcOdooGatewayTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    private StubOdooServer odoo;

    @BeforeEach
    void start() throws IOException {
        odoo = new StubOdooServer();
        try (InputStream in = getClass().getResourceAsStream("/connectors/odoo-picking.json")) {
            odoo.load(JSON.readTree(in));
        }
    }

    @AfterEach
    void stop() {
        odoo.close();
    }

    private static JsonRpcOdooGateway gateway(boolean allowPrivate) {
        WebhookProperties properties = new WebhookProperties(null, null, null, null, null, null, null, null,
                allowPrivate, allowPrivate);
        return new JsonRpcOdooGateway(JSON, new WebhookTargetPolicy(properties), Duration.ofSeconds(5));
    }

    @Test
    @DisplayName("authenticate, then search_read, read and search_count as execute_kw calls")
    void readsDeliveries() {
        JsonRpcOdooGateway gateway = gateway(true);
        OdooGateway.Session session = gateway.authenticate(odoo.baseUrl() + "/", StubOdooServer.DATABASE,
                StubOdooServer.USER, StubOdooServer.API_KEY);
        assertThat(session.uid()).isEqualTo(StubOdooServer.UID);
        assertThat(session.toString()).doesNotContain(StubOdooServer.API_KEY);

        List<JsonNode> pickings = gateway.searchRead(session, "stock.picking",
                List.of(List.of("picking_type_code", "=", "outgoing"), List.of("state", "in", List.of("assigned"))),
                List.of("id", "name"), "write_date asc, id asc", 10);
        assertThat(pickings).hasSize(1);
        assertThat(pickings.get(0).get("name").asString()).isEqualTo("WH/OUT/00412");
        assertThat(gateway.read(session, "res.partner", List.of(58), List.of("name"))).hasSize(1);
        assertThat(gateway.searchCount(session, "stock.picking", List.of(List.of("state", "in", List.of("done")))))
                .isZero();

        gateway.postNote(session, "stock.picking", 412, "<p>hola</p>");
        assertThat(odoo.notes).containsExactly("412|<p>hola</p>");
    }

    @Test
    @DisplayName("a refused login and an Odoo error are OdooExceptions with a message a person can act on")
    void failures() {
        JsonRpcOdooGateway gateway = gateway(true);
        assertThatThrownBy(() -> gateway.authenticate(odoo.baseUrl(), StubOdooServer.DATABASE, StubOdooServer.USER,
                "wrong-key-000000"))
                .isInstanceOf(OdooGateway.OdooException.class)
                .hasMessageContaining("rechazó");

        OdooGateway.Session forged = new OdooGateway.Session(odoo.baseUrl(), StubOdooServer.DATABASE, 7, "forged-key-0000");
        assertThatThrownBy(() -> gateway.searchRead(forged, "stock.picking", List.of(), List.of("id"), null, 1))
                .isInstanceOf(OdooGateway.OdooException.class)
                .hasMessageContaining("Access Denied");
    }

    @Test
    @DisplayName("a loopback or plain-http Odoo is refused unless the deployment allows private targets")
    void ssrfRule() {
        JsonRpcOdooGateway gateway = gateway(false);
        assertThatThrownBy(() -> gateway.authenticate(odoo.baseUrl(), StubOdooServer.DATABASE, StubOdooServer.USER,
                StubOdooServer.API_KEY))
                .isInstanceOf(OdooGateway.OdooException.class)
                .hasMessageContaining("no está permitida");
        assertThat(odoo.calls.get()).isZero();
    }
}
