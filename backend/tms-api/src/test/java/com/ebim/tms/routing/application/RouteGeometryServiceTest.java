package com.ebim.tms.routing.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.routing.application.port.RoutingProviderPort;
import com.ebim.tms.routing.infrastructure.LocalGeodesicRoutingProvider;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.RouteGeometryPort.RouteGeometry;
import com.ebim.tms.shared.reference.TravelEstimate;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The driver map's street line (ADR-045): only a road provider draws it, and a drawn line is cached briefly. */
class RouteGeometryServiceTest {

    private static final GeoPoint A = new GeoPoint(new BigDecimal("-12.0"), new BigDecimal("-77.0"));
    private static final GeoPoint B = new GeoPoint(new BigDecimal("-12.1"), new BigDecimal("-77.0"));
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), ZoneOffset.UTC);

    /** A road adapter that counts how often it is asked. */
    private static final class Road implements RoutingProviderPort {
        final AtomicInteger calls = new AtomicInteger();
        boolean available = true;

        @Override
        public String name() {
            return "OSRM_DRIVING";
        }

        @Override
        public boolean isAvailable() {
            return available;
        }

        @Override
        public Optional<TravelEstimate> estimate(GeoPoint origin, GeoPoint destination) {
            return Optional.empty();
        }

        @Override
        public Optional<RouteGeometry> geometry(List<GeoPoint> waypoints) {
            calls.incrementAndGet();
            return Optional.of(new RouteGeometry("_p~iF~ps|U", 6, name()));
        }
    }

    @Test
    @DisplayName("the local estimator alone draws nothing: empty, and no point leaves the deployment")
    void geodesicDrawsNothing() {
        RouteGeometryService service = new RouteGeometryService(List.of(new LocalGeodesicRoutingProvider(
                new RoutingProperties(null, null, null, null, null, null, null, null), CLOCK)),
                new SimpleMeterRegistry(), CLOCK);
        assertThat(service.roadGeometry(UUID.randomUUID(), List.of(A, B))).isEmpty();
    }

    @Test
    @DisplayName("a road provider's line is served from the cache per company; unavailable or too few points: empty")
    void cachesPerCompany() {
        Road road = new Road();
        RouteGeometryService service = new RouteGeometryService(List.of(road), new SimpleMeterRegistry(), CLOCK);
        UUID company = UUID.randomUUID();

        assertThat(service.roadGeometry(company, List.of(A, B))).isPresent();
        assertThat(service.roadGeometry(company, List.of(A, B))).isPresent();
        assertThat(road.calls).hasValue(1);
        assertThat(service.roadGeometry(UUID.randomUUID(), List.of(A, B))).isPresent();
        assertThat(road.calls).hasValue(2);
        assertThat(service.roadGeometry(company, List.of(B, A))).isPresent();
        assertThat(road.calls).hasValue(3);

        assertThat(service.roadGeometry(company, List.of(A))).isEmpty();
        road.available = false;
        assertThat(service.roadGeometry(UUID.randomUUID(), List.of(A, B))).isEmpty();
    }
}
