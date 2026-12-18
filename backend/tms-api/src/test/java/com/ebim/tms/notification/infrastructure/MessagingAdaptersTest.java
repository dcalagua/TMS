package com.ebim.tms.notification.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.notification.application.CustomerNotificationProperties;
import com.ebim.tms.notification.application.port.CustomerMessagingPort.OutboundMessage;
import com.ebim.tms.notification.application.port.CustomerMessagingPort.SendResult;
import com.ebim.tms.notification.domain.MessageChannel;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * The three providers of ADR-032 against a stub HTTP server on the loopback interface - nothing leaves
 * the machine. Asserts what each adapter puts on the wire and how it reads the answer.
 */
class MessagingAdaptersTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    private HttpServer server;
    private final AtomicReference<String> path = new AtomicReference<>();
    private final AtomicReference<String> authorization = new AtomicReference<>();
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicInteger status = new AtomicInteger(200);
    private final AtomicReference<String> answer = new AtomicReference<>("{}");

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            path.set(exchange.getRequestURI().getPath());
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] out = answer.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status.get(), out.length);
            try (OutputStream stream = exchange.getResponseBody()) {
                stream.write(out);
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private String base() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static OutboundMessage message(MessageChannel channel, String templateKey) {
        return new OutboundMessage(channel, "+51987654321", "Hola María, tu pedido salió: https://x/t/TOKEN",
                templateKey, List.of("María", "TO-1"), "row-1");
    }

    private CustomerNotificationProperties properties() {
        return new CustomerNotificationProperties("WHATSAPP_CLOUD", null, null, null, null, null, null, null, null,
                new CustomerNotificationProperties.WhatsAppCloud(base() + "/v21.0", "wa-token", "1234567890", "es"),
                new CustomerNotificationProperties.Twilio(base(), "AC123", "tw-secret", "+15550001111",
                        "+15550002222", null), null);
    }

    @Test
    @DisplayName("WhatsApp Cloud: a template message to the number without its plus, bearer token, wamid read back")
    void whatsAppTemplate() throws Exception {
        answer.set("{\"messaging_product\":\"whatsapp\",\"messages\":[{\"id\":\"wamid.ABC\"}]}");
        WhatsAppCloudMessagingAdapter adapter = new WhatsAppCloudMessagingAdapter(properties(), JSON);

        SendResult result = adapter.send(message(MessageChannel.WHATSAPP, "pedido_en_camino"));

        assertThat(result.outcome()).isEqualTo(SendResult.Outcome.SENT);
        assertThat(result.providerMessageId()).isEqualTo("wamid.ABC");
        assertThat(path.get()).isEqualTo("/v21.0/1234567890/messages");
        assertThat(authorization.get()).isEqualTo("Bearer wa-token");
        JsonNode sent = JSON.readTree(body.get());
        assertThat(sent.path("to").asString()).isEqualTo("51987654321");
        assertThat(sent.path("type").asString()).isEqualTo("template");
        assertThat(sent.path("template").path("name").asString()).isEqualTo("pedido_en_camino");
        assertThat(sent.path("template").path("language").path("code").asString()).isEqualTo("es");
        assertThat(sent.path("template").path("components").path(0).path("parameters").path(1).path("text").asString())
                .isEqualTo("TO-1");
        assertThat(adapter.supports(MessageChannel.SMS)).isFalse();
    }

    @Test
    @DisplayName("WhatsApp Cloud: without a template the rendered text goes as a text message; 400 is permanent, 503 retryable")
    void whatsAppTextAndErrors() throws Exception {
        WhatsAppCloudMessagingAdapter adapter = new WhatsAppCloudMessagingAdapter(properties(), JSON);
        answer.set("{\"error\":{\"message\":\"Recipient not in allowed list\"}}");
        status.set(400);
        SendResult refused = adapter.send(message(MessageChannel.WHATSAPP, null));
        assertThat(refused.outcome()).isEqualTo(SendResult.Outcome.PERMANENT);
        assertThat(refused.error()).contains("HTTP 400").contains("Recipient not in allowed list");
        JsonNode sent = JSON.readTree(body.get());
        assertThat(sent.path("type").asString()).isEqualTo("text");
        assertThat(sent.path("text").path("body").asString()).contains("tu pedido salió");

        status.set(503);
        assertThat(adapter.send(message(MessageChannel.WHATSAPP, null)).outcome())
                .isEqualTo(SendResult.Outcome.RETRYABLE);
    }

    @Test
    @DisplayName("Twilio: form-encoded, basic auth, whatsapp: prefixes on WhatsApp, plain numbers on SMS, sid read back")
    void twilio() throws Exception {
        answer.set("{\"sid\":\"SM123\",\"status\":\"queued\"}");
        status.set(201);
        TwilioMessagingAdapter adapter = new TwilioMessagingAdapter(properties(), JSON);

        SendResult whatsapp = adapter.send(message(MessageChannel.WHATSAPP, null));
        assertThat(whatsapp.outcome()).isEqualTo(SendResult.Outcome.SENT);
        assertThat(whatsapp.providerMessageId()).isEqualTo("SM123");
        assertThat(path.get()).isEqualTo("/Accounts/AC123/Messages.json");
        assertThat(authorization.get()).startsWith("Basic ");
        Map<String, String> form = form(body.get());
        assertThat(form).containsEntry("To", "whatsapp:+51987654321").containsEntry("From", "whatsapp:+15550002222");
        assertThat(form.get("Body")).contains("tu pedido salió");

        adapter.send(message(MessageChannel.SMS, null));
        assertThat(form(body.get())).containsEntry("To", "+51987654321").containsEntry("From", "+15550001111");

        status.set(429);
        assertThat(adapter.send(message(MessageChannel.SMS, null)).outcome()).isEqualTo(SendResult.Outcome.RETRYABLE);
    }

    @Test
    @DisplayName("an unconfigured provider refuses permanently without a request; LOG sends nothing and reports sent")
    void unconfiguredAndLog() {
        CustomerNotificationProperties empty = new CustomerNotificationProperties(null, null, null, null, null, null,
                null, null, null, null, null, null);
        assertThat(empty.provider()).isEqualTo("LOG");
        assertThat(new WhatsAppCloudMessagingAdapter(empty, JSON).isReady()).isFalse();
        assertThat(new WhatsAppCloudMessagingAdapter(empty, JSON).send(message(MessageChannel.WHATSAPP, null)).outcome())
                .isEqualTo(SendResult.Outcome.PERMANENT);
        assertThat(new TwilioMessagingAdapter(empty, JSON).send(message(MessageChannel.SMS, null)).outcome())
                .isEqualTo(SendResult.Outcome.PERMANENT);
        assertThat(path.get()).as("nothing reached the server").isNull();

        SendResult logged = new LogMessagingAdapter().send(message(MessageChannel.SMS, null));
        assertThat(logged.outcome()).isEqualTo(SendResult.Outcome.SENT);
        assertThat(logged.providerMessageId()).isEqualTo("log-row-1");
        assertThat(empty.toString()).doesNotContain("wa-token");
        assertThat(properties().whatsapp().toString()).doesNotContain("wa-token");
        assertThat(properties().twilio().toString()).doesNotContain("tw-secret");
        assertThat(message(MessageChannel.SMS, null).toString()).doesNotContain("TOKEN");
    }

    private static Map<String, String> form(String encoded) {
        Map<String, String> fields = new java.util.LinkedHashMap<>();
        for (String pair : encoded.split("&")) {
            String[] parts = pair.split("=", 2);
            fields.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
                    URLDecoder.decode(parts.length > 1 ? parts[1] : "", StandardCharsets.UTF_8));
        }
        return fields;
    }
}
