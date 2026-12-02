package com.ebim.tms.routing.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.RouteGeometryPort.RouteGeometry;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * The street line of the driver's map (ADR-045), from a stand-in server that answers the way OSRM 5.x
 * does for {@code /route/v1/driving/...?overview=simplified&geometries=polyline6}. Recorded shape, no real
 * OSRM, no network beyond the loopback.
 */
class OsrmRouteGeometryTest {

    /** A real OSRM answer for three points in Lima, trimmed to what the adapter reads. */
    private static final String RECORDED = """
            {"code":"Ok","waypoints":[{"name":"Avenida Abancay","location":[-77.042793,-12.046374]},
             {"name":"","location":[-77.13279,-12.05278]},{"name":"","location":[-77.0297,-12.1219]}],
             "routes":[{"geometry":"~kgxUbcvupCzBuAj@nKoAd@","legs":[{"distance":9876.5,"duration":1234.5},
             {"distance":15000.1,"duration":1800}],"distance":24876.6,"duration":3034.5,"weight":3034.5}]}
            """;

    private static final GeoPoint LIMA = point("-12.046374", "-77.042793");
    private static final GeoPoint CALLAO = point("-12.052780", "-77.132790");
    private static final GeoPoint MIRAFLORES = point("-12.121900", "-77.029700");

    private HttpServer server;
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final AtomicReference<String> body = new AtomicReference<>(RECORDED);
    private final AtomicReference<Integer> status = new AtomicReference<>(200);

    private static GeoPoint point(String latitude, String longitude) {
        return new GeoPoint(new BigDecimal(latitude), new BigDecimal(longitude));
    }

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestURI().toString());
            byte[] reply = body.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status.get(), reply.length);
            exchange.getResponseBody().write(reply);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private OsrmRoutingProvider provider() {
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        return new OsrmRoutingProvider(new OsrmRoutingProperties(baseUrl, null, Duration.ofSeconds(2),
                Duration.ofSeconds(2), Duration.ofSeconds(2), null, 2, Duration.ofSeconds(30)),
                JsonMapper.builder().build(), Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    @DisplayName("asks /route with polyline6 and a simplified overview, longitude first, and returns the line as is")
    void parsesThePolyline() {
        Optional<RouteGeometry> line = provider().geometry(List.of(LIMA, CALLAO, MIRAFLORES));

        assertThat(line).hasValueSatisfying(geometry -> {
            assertThat(geometry.encodedPolyline()).isEqualTo("~kgxUbcvupCzBuAj@nKoAd@");
            assertThat(geometry.precision()).isEqualTo(6);
            assertThat(geometry.provider()).isEqualTo("OSRM_DRIVING");
        });
        assertThat(requests).singleElement().satisfies(uri -> assertThat(uri)
                .startsWith("/route/v1/driving/-77.042793,-12.046374;-77.13279,-12.05278;-77.0297,-12.1219?")
                .contains("overview=simplified").contains("geometries=polyline6").contains("steps=false"));
    }

    @Test
    @DisplayName("no road, a GeoJSON geometry, too many points or a broken server: empty, never an exception")
    void neverFailsTheRequest() {
        OsrmRoutingProvider osrm = provider();

        status.set(400);
        body.set("{\"code\":\"NoRoute\",\"message\":\"Impossible route between points\"}");
        assertThat(osrm.geometry(List.of(LIMA, CALLAO))).isEmpty();

        status.set(200);
        body.set("{\"code\":\"Ok\",\"routes\":[{\"geometry\":{\"type\":\"LineString\",\"coordinates\":[]}}]}");
        assertThat(osrm.geometry(List.of(LIMA, CALLAO))).isEmpty();

        body.set("not json");
        assertThat(osrm.geometry(List.of(LIMA, CALLAO))).isEmpty();

        int before = requests.size();
        List<GeoPoint> many = new ArrayList<>();
        for (int i = 0; i <= OsrmRoutingProvider.MAX_GEOMETRY_WAYPOINTS; i++) {
            many.add(point("-12." + (100000 + i), "-77.042793"));
        }
        assertThat(osrm.geometry(many)).isEmpty();
        assertThat(osrm.geometry(List.of(LIMA))).isEmpty();
        assertThat(requests).hasSize(before);
    }

    @Test
    @DisplayName("the circuit breaker the routing chain uses covers the line too")
    void sharesTheCircuitBreaker() {
        OsrmRoutingProvider osrm = provider();
        status.set(503);
        body.set("{\"code\":\"Error\"}");
        assertThat(osrm.geometry(List.of(LIMA, CALLAO))).isEmpty();
        assertThat(osrm.geometry(List.of(LIMA, CALLAO))).isEmpty();
        // Two failures in a row with a threshold of 2: the provider stops being asked for a while.
        assertThat(osrm.isAvailable()).isFalse();
    }
}
