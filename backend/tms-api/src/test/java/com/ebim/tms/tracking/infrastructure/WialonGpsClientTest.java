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
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** The Wialon Remote API adapter against a local stand-in - never Gurtam's servers (V85). */
class WialonGpsClientTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private static final GpsProperties PROPERTIES = new GpsProperties(null, null, Duration.ofSeconds(5), null,
            new GpsProperties.Wialon(null, Duration.ofMinutes(4)), true, true);

    private HttpServer server;

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    /** One call as the server saw it: svc, params (JSON text) and sid. */
    private record Call(String svc, String params, String sid) {
    }

    private String serve(List<Call> received, Function<Call, String> answer) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/wialon/ajax.html", exchange -> {
            Map<String, String> form = new HashMap<>();
            for (String pair : new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8).split("&")) {
                String[] parts = pair.split("=", 2);
                form.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
                        parts.length > 1 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "");
            }
            Call call = new Call(form.get("svc"), form.get("params"), form.get("sid"));
            received.add(call);
            byte[] body = answer.apply(call).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static Account account(String base) {
        return new Account(UUID.randomUUID(), UUID.randomUUID(), base, Map.of("token", "a1b2c3d4e5f6a1b2c3d4e5f6"));
    }

    private static final String UNITS = """
            {"searchSpec":{},"totalItemsCount":2,"items":[
              {"nm":"ABC-123 Volvo","id":7001,"pos":{"t":1796050800,"y":-12.0464,"x":-77.0428,"z":150,"s":55,"c":270,"sc":9},
               "pflds":{"1":{"id":1,"n":"registration_plate","v":"ABC-123"}}},
              {"nm":"Sin señal","id":7002}]}
            """;

    @Test
    @DisplayName("logs in with the token, then searches units with the last-position flag and the session id")
    void loginAndSearch() throws IOException {
        List<Call> received = new CopyOnWriteArrayList<>();
        String base = serve(received, call -> "token/login".equals(call.svc())
                ? "{\"eid\":\"SID-1\",\"user\":{\"nm\":\"api\"}}" : UNITS);
        WialonGpsClient client = new WialonGpsClient(new GpsEndpointPolicy(PROPERTIES), JSON, PROPERTIES,
                Clock.systemUTC());
        Account account = account(base);

        List<Fix> fixes = client.fetchPositions(account, null);
        List<Device> devices = client.listDevices(account);

        assertThat(fixes).hasSize(1);
        Fix fix = fixes.getFirst();
        assertThat(fix.externalDeviceId()).isEqualTo("7001");
        assertThat(fix.latitude()).isEqualByComparingTo("-12.0464");
        assertThat(fix.longitude()).isEqualByComparingTo("-77.0428");
        assertThat(fix.speedKph()).isEqualByComparingTo("55");
        assertThat(fix.headingDegrees()).isEqualByComparingTo("270");
        assertThat(fix.recordedAt()).isEqualTo(OffsetDateTime.ofInstant(Instant.ofEpochSecond(1796050800L), ZoneOffset.UTC));
        assertThat(devices).containsExactly(new Device("7001", "ABC-123 Volvo", "ABC-123"), new Device("7002", "Sin señal", null));

        assertThat(received.getFirst().svc()).isEqualTo("token/login");
        assertThat(received.getFirst().params()).contains("a1b2c3d4e5f6a1b2c3d4e5f6");
        Call search = received.get(1);
        assertThat(search.svc()).isEqualTo("core/search_items");
        assertThat(search.sid()).isEqualTo("SID-1");
        assertThat(JSON.readTree(search.params()).path("flags").asInt())
                .isEqualTo(WialonGpsClient.FLAG_BASE | WialonGpsClient.FLAG_LAST_POSITION);
        assertThat(JSON.readTree(search.params()).path("spec").path("itemsType").asString()).isEqualTo("avl_unit");
        // One login for both calls: the session is reused.
        assertThat(received.stream().filter(call -> "token/login".equals(call.svc()))).hasSize(1);
    }

    @Test
    @DisplayName("an invalid session (error 1) logs in again once and retries")
    void reloginOnInvalidSession() throws IOException {
        AtomicInteger logins = new AtomicInteger();
        String base = serve(new CopyOnWriteArrayList<>(), call -> {
            if ("token/login".equals(call.svc())) {
                return "{\"eid\":\"SID-" + logins.incrementAndGet() + "\"}";
            }
            return "SID-1".equals(call.sid()) ? "{\"error\":1}" : UNITS;
        });
        WialonGpsClient client = new WialonGpsClient(new GpsEndpointPolicy(PROPERTIES), JSON, PROPERTIES,
                Clock.systemUTC());

        assertThat(client.fetchPositions(account(base), null)).hasSize(1);
        assertThat(logins.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("an idle session gets a keep-alive (avl_evts) before it is used; a dead one, a new login")
    void keepsTheSessionAlive() throws IOException {
        List<Call> received = new CopyOnWriteArrayList<>();
        AtomicInteger logins = new AtomicInteger();
        String base = serve(received, call -> switch (call.svc()) {
            case "token/login" -> "{\"eid\":\"SID-" + logins.incrementAndGet() + "\"}";
            case "avl_evts" -> "SID-1".equals(call.sid()) && logins.get() == 1 ? "{\"tm\":1,\"events\":[]}" : "{\"error\":1}";
            default -> UNITS;
        });
        MutableClock clock = new MutableClock(Instant.parse("2026-11-30T15:00:00Z"));
        WialonGpsClient client = new WialonGpsClient(new GpsEndpointPolicy(PROPERTIES), JSON, PROPERTIES, clock);
        Account account = account(base);

        client.fetchPositions(account, null);
        clock.advance(Duration.ofMinutes(4).plusSeconds(10));
        client.fetchPositions(account, null);
        assertThat(received).extracting(Call::svc)
                .containsExactly("token/login", "core/search_items", "avl_evts", "core/search_items");

        // A gap longer than Wialon keeps a session: the keep-alive answers "invalid session", so log in again.
        received.clear();
        logins.set(5);
        clock.advance(Duration.ofMinutes(10));
        client.fetchPositions(account, null);
        assertThat(received).extracting(Call::svc)
                .containsExactly("avl_evts", "token/login", "core/search_items");
    }

    @Test
    @DisplayName("a refused token is AUTH; error 1003 is RATE_LIMITED")
    void classifiesFailures() throws IOException {
        String refusing = serve(new CopyOnWriteArrayList<>(), call -> "{\"error\":8}");
        WialonGpsClient client = new WialonGpsClient(new GpsEndpointPolicy(PROPERTIES), JSON, PROPERTIES,
                Clock.systemUTC());
        assertThatThrownBy(() -> client.listDevices(account(refusing)))
                .isInstanceOfSatisfying(GpsProviderException.class,
                        failure -> assertThat(failure.kind()).isEqualTo(GpsProviderException.Kind.AUTH));
        stop();

        String busy = serve(new CopyOnWriteArrayList<>(), call -> "token/login".equals(call.svc())
                ? "{\"eid\":\"SID\"}" : "{\"error\":1003}");
        assertThatThrownBy(() -> client.fetchPositions(account(busy), null))
                .isInstanceOfSatisfying(GpsProviderException.class,
                        failure -> assertThat(failure.kind()).isEqualTo(GpsProviderException.Kind.RATE_LIMITED));
    }

    @Test
    @DisplayName("refuses an http:// or internal endpoint when the development flags are off")
    void endpointPolicyHoldsInProduction() {
        GpsProperties strict = new GpsProperties(null, null, null, null, null, false, false);
        GpsEndpointPolicy policy = new GpsEndpointPolicy(strict);
        assertThatThrownBy(() -> policy.require("http://hst-api.wialon.com", com.ebim.tms.tracking.domain.GpsProvider.WIALON))
                .hasMessageContaining("https");
        assertThatThrownBy(() -> policy.require("https://127.0.0.1:8443", com.ebim.tms.tracking.domain.GpsProvider.WIALON))
                .hasMessageContaining("own network");
        assertThatThrownBy(() -> policy.require("https://my.example.com", com.ebim.tms.tracking.domain.GpsProvider.GEOTAB))
                .hasMessageContaining("geotab.com");
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
