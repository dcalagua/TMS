package com.ebim.tms.routing.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.RoutingSource;
import com.ebim.tms.shared.reference.TravelEstimate;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * The OSRM adapter against a stand-in server that answers the way OSRM 5.x does: {@code code: Ok}
 * with metres and seconds, {@code NoRoute} as HTTP 400, null cells in a table for unroutable
 * pairs. No real OSRM and no network beyond the loopback.
 */
class OsrmRoutingProviderTest {

    private static final GeoPoint LIMA = point("-12.046374", "-77.042793");
    private static final GeoPoint CALLAO = point("-12.052780", "-77.132790");
    private static final GeoPoint MIRAFLORES = point("-12.121900", "-77.029700");
    private static final GeoPoint SURCO = point("-12.145000", "-76.991000");

    private HttpServer server;
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private volatile Function<HttpExchange, Reply> handler = exchange -> new Reply(404, "{}");
    private MutableClock clock;

    private record Reply(int status, String body) {}

    private static GeoPoint point(String latitude, String longitude) {
        return new GeoPoint(new BigDecimal(latitude), new BigDecimal(longitude));
    }

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestURI().toString());
            Reply reply = handler.apply(exchange);
            byte[] body = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(reply.status(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        clock = new MutableClock(Instant.parse("2026-11-30T10:00:00Z"));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private OsrmRoutingProvider provider(Integer maxTableLocations) {
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
        return new OsrmRoutingProvider(new OsrmRoutingProperties(baseUrl, null, Duration.ofSeconds(2),
                Duration.ofSeconds(2), Duration.ofSeconds(2), maxTableLocations, 2, Duration.ofSeconds(30)),
                JsonMapper.builder().build(), clock);
    }

    @Test
    @DisplayName("one leg is asked of /route with lon,lat order and comes back as a road figure")
    void route() {
        handler = exchange -> new Reply(200,
                "{\"code\":\"Ok\",\"routes\":[{\"distance\":12345.6,\"duration\":1501.2}]}");

        TravelEstimate estimate = provider(null).estimate(LIMA, CALLAO).orElseThrow();

        assertThat(requests).singleElement().satisfies(uri -> assertThat(uri)
                .startsWith("/route/v1/driving/-77.042793,-12.046374;-77.13279,-12.05278?")
                .contains("overview=false"));
        assertThat(estimate.distanceKm()).isEqualByComparingTo("12.346");
        // 1501.2 s is 25.02 min: rounded up, never to nearest.
        assertThat(estimate.travelMinutes()).isEqualTo(26);
        assertThat(estimate.source()).isEqualTo(RoutingSource.PROVIDER);
        assertThat(estimate.isEstimated()).isFalse();
        assertThat(estimate.provider()).isEqualTo("OSRM_DRIVING");
    }

    @Test
    @DisplayName("NoRoute is an answer, not a failure: empty, and the circuit stays closed")
    void noRoute() {
        handler = exchange -> new Reply(400, "{\"code\":\"NoRoute\",\"message\":\"Impossible route\"}");
        OsrmRoutingProvider osrm = provider(null);

        assertThat(osrm.estimate(LIMA, CALLAO)).isEmpty();
        assertThat(osrm.estimate(LIMA, CALLAO)).isEmpty();
        assertThat(osrm.estimate(LIMA, CALLAO)).isEmpty();

        assertThat(osrm.isAvailable()).isTrue();
    }

    @Test
    @DisplayName("a failing server is empty, never an exception, and opens the circuit for the cooldown")
    void circuitBreaker() {
        handler = exchange -> new Reply(500, "<html>bad gateway</html>");
        OsrmRoutingProvider osrm = provider(null);

        assertThat(osrm.estimate(LIMA, CALLAO)).isEmpty();
        assertThat(osrm.isAvailable()).isTrue();
        assertThat(osrm.matrix(List.of(LIMA), List.of(CALLAO))).isEmpty();
        // Threshold 2: the second consecutive failure opens it.
        assertThat(osrm.isAvailable()).isFalse();

        clock.advance(Duration.ofSeconds(31));
        assertThat(osrm.isAvailable()).isTrue();
    }

    @Test
    @DisplayName("an unreachable server is empty, never an exception")
    void unreachable() {
        OsrmRoutingProvider osrm = new OsrmRoutingProvider(new OsrmRoutingProperties("http://127.0.0.1:1", null,
                Duration.ofMillis(500), Duration.ofMillis(500), Duration.ofMillis(500), null, 3, null),
                JsonMapper.builder().build(), clock);

        assertThat(osrm.estimate(LIMA, CALLAO)).isEmpty();
        assertThat(osrm.matrix(List.of(LIMA), List.of(CALLAO))).isEmpty();
    }

    @Test
    @DisplayName("without a base URL the adapter says it is unavailable, and RoutingService never asks it")
    void unconfigured() {
        OsrmRoutingProvider osrm = new OsrmRoutingProvider(
                new OsrmRoutingProperties(" ", null, null, null, null, null, null, null),
                JsonMapper.builder().build(), clock);

        assertThat(osrm.isAvailable()).isFalse();
    }

    @Test
    @DisplayName("a matrix is one /table request with sources, destinations and both annotations")
    void table() {
        handler = exchange -> new Reply(200, """
                {"code":"Ok",
                 "durations":[[600.0, null],[0.0, 900.5]],
                 "distances":[[8000.0, null],[0.0, 10500.0]]}
                """);

        Map<RoutingPort.Leg, TravelEstimate> table =
                provider(null).matrix(List.of(LIMA, CALLAO), List.of(CALLAO, MIRAFLORES));

        assertThat(requests).singleElement().satisfies(uri -> assertThat(uri)
                .startsWith("/table/v1/driving/")
                .contains("sources=0;1")
                .contains("destinations=2;3")
                .contains("annotations=duration,distance"));
        assertThat(table.get(new RoutingPort.Leg(LIMA, CALLAO)).distanceKm()).isEqualByComparingTo("8.000");
        assertThat(table.get(new RoutingPort.Leg(LIMA, CALLAO)).travelMinutes()).isEqualTo(10);
        // A null cell is "no road": absent, so RoutingService estimates it.
        assertThat(table).doesNotContainKey(new RoutingPort.Leg(LIMA, MIRAFLORES));
        // The diagonal is not answered.
        assertThat(table).doesNotContainKey(new RoutingPort.Leg(CALLAO, CALLAO));
        assertThat(table.get(new RoutingPort.Leg(CALLAO, MIRAFLORES)).travelMinutes()).isEqualTo(16);
        assertThat(table.values()).allSatisfy(answer -> assertThat(answer.source()).isEqualTo(RoutingSource.PROVIDER));
    }

    @Test
    @DisplayName("a matrix larger than the server's table size is split into blocks that fit")
    void tableIsChunked() {
        // max 4 locations per request: blocks of 2 sources x 2 destinations.
        handler = exchange -> {
            String query = exchange.getRequestURI().getQuery();
            int sources = query.split("sources=")[1].split("&")[0].split(";").length;
            int destinations = query.split("destinations=")[1].split("&")[0].split(";").length;
            StringBuilder durations = new StringBuilder("[");
            for (int s = 0; s < sources; s++) {
                durations.append(s == 0 ? "" : ",").append("[");
                for (int d = 0; d < destinations; d++) {
                    durations.append(d == 0 ? "" : ",").append("120.0");
                }
                durations.append("]");
            }
            durations.append("]");
            return new Reply(200, "{\"code\":\"Ok\",\"durations\":" + durations + ",\"distances\":" + durations + "}");
        };
        List<GeoPoint> points = List.of(LIMA, CALLAO, MIRAFLORES, SURCO);

        Map<RoutingPort.Leg, TravelEstimate> table = provider(4).matrix(points, points);

        assertThat(requests).hasSize(4);
        assertThat(requests).allSatisfy(uri -> assertThat(uri.split("\\?")[0].split(";")).hasSize(4));
        // 16 pairs minus the 4 on the diagonal.
        assertThat(table).hasSize(12);
    }

    @Test
    @DisplayName("an OSRM that answers durations without distances is a failure, not half an answer")
    void tableWithoutDistances() {
        handler = exchange -> new Reply(200, "{\"code\":\"Ok\",\"durations\":[[60.0]]}");

        assertThat(provider(null).matrix(List.of(LIMA), List.of(CALLAO))).isEmpty();
    }

    /** A clock a test can move, for the circuit's cooldown. */
    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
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
