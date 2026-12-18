package com.ebim.tms.tracking.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ebim.tms.tracking.application.GpsProperties;
import com.ebim.tms.tracking.application.port.GpsProviderClient.Account;
import com.ebim.tms.tracking.application.port.GpsProviderClient.Device;
import com.ebim.tms.tracking.application.port.GpsProviderClient.Fix;
import com.ebim.tms.tracking.domain.GpsProviderException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** The MyGeotab JSON-RPC adapter against local stand-ins - never the real Geotab (V85). */
class GeotabGpsClientTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private static final GpsProperties PROPERTIES = new GpsProperties(null, null, Duration.ofSeconds(5),
            new GpsProperties.Geotab(null, List.of("127.0.0.1")), null, true, true);

    private final List<HttpServer> servers = new CopyOnWriteArrayList<>();

    @AfterEach
    void stop() {
        servers.forEach(server -> server.stop(0));
    }

    /** A JSON-RPC server: each request body (parsed) to the answer body; records what it got. */
    private String serve(List<JsonNode> received, Function<JsonNode, String> answer) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/apiv1", exchange -> {
            JsonNode request = JSON.readTree(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            received.add(request);
            byte[] body = answer.apply(request).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        servers.add(server);
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static GeotabGpsClient client() {
        return new GeotabGpsClient(new GpsEndpointPolicy(PROPERTIES), JSON, PROPERTIES);
    }

    private static Account account(String server) {
        return new Account(UUID.randomUUID(), UUID.randomUUID(), server,
                Map.of("database", "acme_pe", "userName", "api@acme.pe", "password", "s3cr3t"));
    }

    private static String authenticated(String path, String session) {
        return "{\"result\":{\"credentials\":{\"database\":\"acme_pe\",\"sessionId\":\"" + session
                + "\",\"userName\":\"api@acme.pe\"},\"path\":\"" + path + "\"},\"jsonrpc\":\"2.0\"}";
    }

    private static final String STATUSES = """
            {"result":[
              {"device":{"id":"b1"},"latitude":-12.0464,"longitude":-77.0428,"speed":42.5,"bearing":180,
               "dateTime":"2026-11-30T15:00:00.000Z","isDeviceCommunicating":true},
              {"device":{"id":"b2"},"latitude":0,"longitude":0,"speed":0,"bearing":0,
               "dateTime":"2026-11-30T15:00:00.000Z"}]}
            """;

    private static final String LOGS = """
            {"result":[{"device":{"id":"b1"},"latitude":-12.05,"longitude":-77.05,"speed":38,
              "dateTime":"2026-11-30T14:58:00.000Z"}]}
            """;

    private static String typeName(JsonNode request) {
        return request.path("params").path("typeName").asString();
    }

    @Test
    @DisplayName("authenticates once, then reads DeviceStatusInfo and the LogRecord backfill with the session")
    void authenticatesAndReadsPositions() throws IOException {
        List<JsonNode> received = new CopyOnWriteArrayList<>();
        String server = serve(received, request -> switch (request.path("method").asString()) {
            case "Authenticate" -> authenticated("ThisServer", "S-1");
            default -> "DeviceStatusInfo".equals(typeName(request)) ? STATUSES : LOGS;
        });
        GeotabGpsClient client = client();
        Account account = account(server);

        List<Fix> fixes = client.fetchPositions(account, OffsetDateTime.parse("2026-11-30T14:50:00Z"));

        assertThat(fixes).extracting(Fix::externalDeviceId).containsExactly("b1", "b1");
        Fix latest = fixes.getFirst();
        assertThat(latest.latitude()).isEqualByComparingTo("-12.0464");
        assertThat(latest.speedKph()).isEqualByComparingTo("42.5");
        assertThat(latest.headingDegrees()).isEqualByComparingTo("180");
        assertThat(latest.recordedAt()).isEqualTo(OffsetDateTime.parse("2026-11-30T15:00:00Z"));
        assertThat(received.getFirst().path("params").path("password").asString()).isEqualTo("s3cr3t");
        JsonNode logCall = received.get(2);
        assertThat(typeName(logCall)).isEqualTo("LogRecord");
        assertThat(logCall.path("params").path("search").path("fromDate").asString()).isEqualTo("2026-11-30T14:50:00.000Z");
        assertThat(logCall.path("params").path("credentials").path("sessionId").asString()).isEqualTo("S-1");
        assertThat(logCall.path("params").path("credentials").has("password")).isFalse();

        // The session is reused: a second poll does not authenticate again.
        client.fetchPositions(account, null);
        assertThat(received.stream().filter(r -> "Authenticate".equals(r.path("method").asString()))).hasSize(1);
    }

    @Test
    @DisplayName("follows the federation redirect named by 'path' for every later call")
    void followsTheServerRedirect() throws IOException {
        List<JsonNode> onHome = new CopyOnWriteArrayList<>();
        List<JsonNode> onData = new CopyOnWriteArrayList<>();
        String data = serve(onData, request -> "{\"result\":[{\"id\":\"b9\",\"name\":\"Truck ABC-123\","
                + "\"licensePlate\":\"ABC-123\"}]}");
        String dataHost = data.substring("http://".length());
        String home = serve(onHome, request -> authenticated(dataHost, "S-REDIRECT"));

        List<Device> devices = client().listDevices(account(home));

        assertThat(devices).containsExactly(new Device("b9", "Truck ABC-123", "ABC-123"));
        assertThat(onHome).hasSize(1);
        assertThat(onData).hasSize(1);
        assertThat(typeName(onData.getFirst())).isEqualTo("Device");
    }

    @Test
    @DisplayName("refuses a federation redirect to a host outside the allowed Geotab hosts")
    void refusesARedirectOutsideGeotab() throws IOException {
        String home = serve(new CopyOnWriteArrayList<>(), request -> authenticated("evil.example.com", "S-X"));
        assertThatThrownBy(() -> client().listDevices(account(home)))
                .hasMessageContaining("Geotab server");
    }

    @Test
    @DisplayName("an expired session (InvalidUserException) re-authenticates once and retries")
    void reauthenticatesOnInvalidUser() throws IOException {
        AtomicInteger logins = new AtomicInteger();
        List<JsonNode> received = new CopyOnWriteArrayList<>();
        String server = serve(received, request -> {
            if ("Authenticate".equals(request.path("method").asString())) {
                return authenticated("ThisServer", "S-" + logins.incrementAndGet());
            }
            if ("S-1".equals(request.path("params").path("credentials").path("sessionId").asString())) {
                return "{\"error\":{\"code\":-32000,\"message\":\"Incorrect login credentials\","
                        + "\"errors\":[{\"name\":\"InvalidUserException\",\"message\":\"expired\"}]}}";
            }
            return STATUSES;
        });

        List<Fix> fixes = client().fetchPositions(account(server), null);

        assertThat(fixes).hasSize(1);
        assertThat(logins.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("a refused login is AUTH; OverLimitException is RATE_LIMITED")
    void classifiesFailures() throws IOException {
        String refusing = serve(new CopyOnWriteArrayList<>(), request -> "{\"error\":{\"message\":\"bad\","
                + "\"data\":{\"type\":\"InvalidUserException\"}}}");
        assertThatThrownBy(() -> client().listDevices(account(refusing)))
                .isInstanceOfSatisfying(GpsProviderException.class,
                        failure -> assertThat(failure.kind()).isEqualTo(GpsProviderException.Kind.AUTH));

        String limited = serve(new CopyOnWriteArrayList<>(), request ->
                "Authenticate".equals(request.path("method").asString()) ? authenticated("ThisServer", "S")
                        : "{\"error\":{\"message\":\"API calls quota exceeded\",\"errors\":[{\"name\":\"OverLimitException\"}]}}");
        assertThatThrownBy(() -> client().fetchPositions(account(limited), null))
                .isInstanceOfSatisfying(GpsProviderException.class,
                        failure -> assertThat(failure.kind()).isEqualTo(GpsProviderException.Kind.RATE_LIMITED));
    }

    @Test
    @DisplayName("never prints the credential: the account's toString leaves secrets out")
    void accountDoesNotPrintSecrets() {
        assertThat(account("https://my.geotab.com").toString()).doesNotContain("s3cr3t").doesNotContain("api@acme.pe");
    }
}
