package com.ebim.tms.notification.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.notification.application.PushProperties;
import com.ebim.tms.notification.application.port.PushNotificationPort.PushMessage;
import com.ebim.tms.notification.application.port.PushNotificationPort.PushResult;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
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
 * ADR-039's FCM adapter against a stand-in of Google's token endpoint and of FCM HTTP v1 on the loopback
 * interface - nothing leaves the machine. The service account is a key pair generated here, so the test
 * can verify the JWT assertion's signature exactly as Google would.
 */
class FcmPushAdapterTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private static final String DEVICE_TOKEN = "fcm-registration-token-of-the-phone";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC);

    private HttpServer server;
    private KeyPair keys;
    private final List<String> assertions = new CopyOnWriteArrayList<>();
    private final List<String> sendBodies = new CopyOnWriteArrayList<>();
    private final List<String> bearers = new CopyOnWriteArrayList<>();
    private final AtomicInteger tokenCalls = new AtomicInteger();
    private final AtomicInteger sendStatus = new AtomicInteger(200);
    private final AtomicReference<String> sendAnswer =
            new AtomicReference<>("{\"name\":\"projects/tms-demo/messages/0:1700000000000000%abc\"}");
    /** How many of the next sends answer 401 before the configured status. */
    private final AtomicInteger unauthorizedSends = new AtomicInteger();

    @BeforeEach
    void start() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        keys = generator.generateKeyPair();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/token", this::token);
        server.createContext("/v1/projects/", this::send);
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private String base() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private void token(HttpExchange exchange) throws IOException {
        tokenCalls.incrementAndGet();
        String form = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        Map<String, String> fields = new java.util.HashMap<>();
        for (String pair : form.split("&")) {
            String[] parts = pair.split("=", 2);
            fields.put(parts[0], URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
        }
        assertions.add(fields.get("assertion"));
        boolean ok = FcmPushAdapter.JWT_BEARER.equals(fields.get("grant_type")) && verifies(fields.get("assertion"));
        reply(exchange, ok ? 200 : 400, ok
                ? "{\"access_token\":\"ya29.access-" + tokenCalls.get() + "\",\"expires_in\":3599,\"token_type\":\"Bearer\"}"
                : "{\"error\":\"invalid_grant\"}");
    }

    private void send(HttpExchange exchange) throws IOException {
        bearers.add(exchange.getRequestHeaders().getFirst("Authorization"));
        sendBodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        if (unauthorizedSends.get() > 0) {
            unauthorizedSends.decrementAndGet();
            reply(exchange, 401, "{\"error\":{\"code\":401,\"status\":\"UNAUTHENTICATED\",\"message\":\"expired\"}}");
            return;
        }
        reply(exchange, sendStatus.get(), sendAnswer.get());
    }

    private static void reply(HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private boolean verifies(String jwt) {
        try {
            String[] parts = jwt.split("\\.");
            Signature verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(keys.getPublic());
            verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
            return verifier.verify(Base64.getUrlDecoder().decode(parts[2]));
        } catch (Exception broken) {
            return false;
        }
    }

    private FcmPushAdapter adapter() {
        String pem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                        .encodeToString(keys.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n";
        String account = JSON.writeValueAsString(Map.of(
                "type", "service_account",
                "project_id", "tms-demo",
                "client_email", "tms-push@tms-demo.iam.gserviceaccount.com",
                "private_key", pem,
                "token_uri", base() + "/token"));
        PushProperties properties = new PushProperties("FCM", null, null, null, null, null, Duration.ofSeconds(5),
                null, null, new PushProperties.Fcm(null, account, null, null, null, base(), "tms_driver"));
        return new FcmPushAdapter(properties, JSON, CLOCK, HttpClient.newHttpClient());
    }

    private static PushMessage message() {
        return new PushMessage("Mensaje de la oficina · SH-0001", "Sí, en portería 2.",
                Map.of("type", "CHAT_MESSAGE", "tripId", "trip-1"), "chat_message-trip-1");
    }

    @Test
    @DisplayName("exchanges a signed JWT for an access token, sends the v1 message with it, and reuses the token")
    void tokenExchangeAndSend() {
        FcmPushAdapter adapter = adapter();
        assertThat(adapter.isReady()).isTrue();

        PushResult first = adapter.send(DEVICE_TOKEN, message());
        PushResult second = adapter.send(DEVICE_TOKEN, message());

        assertThat(first.outcome()).isEqualTo(PushResult.Outcome.SENT);
        assertThat(first.providerMessageId()).startsWith("projects/tms-demo/messages/");
        assertThat(second.outcome()).isEqualTo(PushResult.Outcome.SENT);
        // One token for both sends: cached until a minute before it expires.
        assertThat(tokenCalls.get()).isEqualTo(1);
        assertThat(bearers).containsOnly("Bearer ya29.access-1");

        JsonNode claims = JSON.readTree(Base64.getUrlDecoder().decode(assertions.get(0).split("\\.")[1]));
        assertThat(claims.path("iss").asString()).isEqualTo("tms-push@tms-demo.iam.gserviceaccount.com");
        assertThat(claims.path("scope").asString()).isEqualTo(FcmPushAdapter.SCOPE);
        assertThat(claims.path("aud").asString()).isEqualTo(base() + "/token");
        assertThat(claims.path("exp").asLong() - claims.path("iat").asLong()).isEqualTo(3600);

        JsonNode body = JSON.readTree(sendBodies.get(0)).path("message");
        assertThat(body.path("token").asString()).isEqualTo(DEVICE_TOKEN);
        assertThat(body.path("notification").path("title").asString()).isEqualTo("Mensaje de la oficina · SH-0001");
        assertThat(body.path("data").path("type").asString()).isEqualTo("CHAT_MESSAGE");
        assertThat(body.path("android").path("priority").asString()).isEqualTo("HIGH");
        assertThat(body.path("android").path("notification").path("channel_id").asString()).isEqualTo("tms_driver");
    }

    @Test
    @DisplayName("UNREGISTERED is an invalid token (the device is revoked); the error never carries the token")
    void unregistered() {
        sendStatus.set(404);
        sendAnswer.set("""
                {"error":{"code":404,"message":"Requested entity was not found for %s","status":"NOT_FOUND",
                 "details":[{"@type":"type.googleapis.com/google.firebase.fcm.v1.FcmError","errorCode":"UNREGISTERED"}]}}
                """.formatted(DEVICE_TOKEN));

        PushResult result = adapter().send(DEVICE_TOKEN, message());

        assertThat(result.outcome()).isEqualTo(PushResult.Outcome.INVALID_TOKEN);
        assertThat(result.error()).contains("NOT_FOUND").doesNotContain(DEVICE_TOKEN);
    }

    @Test
    @DisplayName("SENDER_ID_MISMATCH is an invalid token; 503 is worth another try; another 400 is final")
    void otherAnswers() {
        sendStatus.set(403);
        sendAnswer.set("{\"error\":{\"code\":403,\"status\":\"PERMISSION_DENIED\",\"message\":\"x\",\"details\":"
                + "[{\"errorCode\":\"SENDER_ID_MISMATCH\"}]}}");
        assertThat(adapter().send(DEVICE_TOKEN, message()).outcome()).isEqualTo(PushResult.Outcome.INVALID_TOKEN);

        sendStatus.set(503);
        sendAnswer.set("{\"error\":{\"code\":503,\"status\":\"UNAVAILABLE\",\"message\":\"later\"}}");
        assertThat(adapter().send(DEVICE_TOKEN, message()).outcome()).isEqualTo(PushResult.Outcome.RETRYABLE);

        sendStatus.set(400);
        sendAnswer.set("{\"error\":{\"code\":400,\"status\":\"INVALID_ARGUMENT\",\"message\":\"data must be strings\"}}");
        assertThat(adapter().send(DEVICE_TOKEN, message()).outcome()).isEqualTo(PushResult.Outcome.PERMANENT);

        sendAnswer.set("{\"error\":{\"code\":400,\"status\":\"INVALID_ARGUMENT\",\"message\":\"The registration token"
                + " is not a valid FCM registration token\",\"details\":[{\"errorCode\":\"INVALID_ARGUMENT\"}]}}");
        assertThat(adapter().send(DEVICE_TOKEN, message()).outcome()).isEqualTo(PushResult.Outcome.INVALID_TOKEN);
    }

    @Test
    @DisplayName("a 401 from FCM drops the cached access token and retries once with a fresh one")
    void refreshesOnUnauthorized() {
        FcmPushAdapter adapter = adapter();
        adapter.send(DEVICE_TOKEN, message());
        unauthorizedSends.set(1);

        PushResult result = adapter.send(DEVICE_TOKEN, message());

        assertThat(result.outcome()).isEqualTo(PushResult.Outcome.SENT);
        assertThat(tokenCalls.get()).isEqualTo(2);
        assertThat(bearers).containsExactly("Bearer ya29.access-1", "Bearer ya29.access-1", "Bearer ya29.access-2");
    }

    @Test
    @DisplayName("without a usable service account the adapter is not ready and fails each push permanently")
    void notConfigured() {
        PushProperties properties = new PushProperties("FCM", null, null, null, null, null, null, null, null,
                new PushProperties.Fcm("tms-demo", null, "a@b", "not a key", null, base(), null));
        FcmPushAdapter adapter = new FcmPushAdapter(properties, JSON, CLOCK, HttpClient.newHttpClient());

        assertThat(adapter.isReady()).isFalse();
        assertThat(adapter.send(DEVICE_TOKEN, message()).outcome()).isEqualTo(PushResult.Outcome.PERMANENT);
        assertThat(tokenCalls.get()).isZero();
        assertThat(properties.fcm().toString()).doesNotContain("not a key");
    }
}
