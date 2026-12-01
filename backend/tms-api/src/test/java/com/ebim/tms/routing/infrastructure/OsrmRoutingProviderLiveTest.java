package com.ebim.tms.routing.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.RoutingSource;
import com.ebim.tms.shared.reference.TravelEstimate;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.json.JsonMapper;

/**
 * The OSRM adapter against a <b>real</b> OSRM serving Lima + Callao (the image built from
 * {@code ops/osrm/Dockerfile}). Skipped unless {@code TMS_OSRM_LIVE_URL} is set, so CI never needs
 * a map:
 *
 * <pre>
 *   docker build -t tms-osrm-lima ops/osrm &amp;&amp; docker run -d -p 5000:5000 tms-osrm-lima
 *   TMS_OSRM_LIVE_URL=http://localhost:5000 ./mvnw -Dtest=OsrmRoutingProviderLiveTest test
 * </pre>
 *
 * The bounds are deliberately loose: the map changes with every rebuild, the point is that the
 * adapter reads road figures (not a straight line) and that a 10 x 10 table comes back whole.
 */
@EnabledIfEnvironmentVariable(named = "TMS_OSRM_LIVE_URL", matches = "https?://.+")
class OsrmRoutingProviderLiveTest {

    private static final GeoPoint MIRAFLORES = point("-12.1210", "-77.0300");
    private static final GeoPoint SAN_ISIDRO = point("-12.0970", "-77.0365");

    private static GeoPoint point(String latitude, String longitude) {
        return new GeoPoint(new BigDecimal(latitude), new BigDecimal(longitude));
    }

    private static OsrmRoutingProvider provider() {
        return new OsrmRoutingProvider(new OsrmRoutingProperties(System.getenv("TMS_OSRM_LIVE_URL"), null,
                Duration.ofSeconds(2), Duration.ofSeconds(5), Duration.ofSeconds(20), 300, 3, Duration.ofSeconds(30)),
                JsonMapper.builder().build(), Clock.systemUTC());
    }

    @Test
    @DisplayName("Miraflores -> San Isidro is a road leg of a few km, longer than the straight line")
    void route() {
        TravelEstimate leg = provider().estimate(MIRAFLORES, SAN_ISIDRO).orElseThrow();

        assertThat(leg.source()).isEqualTo(RoutingSource.PROVIDER);
        assertThat(leg.provider()).isEqualTo("OSRM_DRIVING");
        // Straight line is ~2.75 km; by road it is longer but nowhere near 10 km.
        assertThat(leg.distanceKm()).isBetween(new BigDecimal("2.8"), new BigDecimal("10"));
        assertThat(leg.travelMinutes()).isBetween(2L, 30L);
    }

    @Test
    @DisplayName("a 10 x 10 Lima table comes back with every off-diagonal leg measured by road")
    void table() {
        List<GeoPoint> lima = List.of(
                MIRAFLORES, SAN_ISIDRO,
                point("-12.0464", "-77.0428"),  // Cercado de Lima
                point("-12.0528", "-77.1328"),  // Callao
                point("-12.1450", "-76.9910"),  // Surco
                point("-12.0770", "-76.9480"),  // Ate
                point("-11.9900", "-77.0600"),  // Los Olivos
                point("-12.0010", "-77.1140"),  // Aeropuerto / Callao
                point("-12.2600", "-76.8700"),  // Lurin
                point("-12.1620", "-76.9640")); // Villa Maria del Triunfo
        Map<RoutingPort.Leg, TravelEstimate> matrix = provider().matrix(lima, lima);

        long measured = matrix.entrySet().stream()
                .filter(entry -> !entry.getKey().origin().equals(entry.getKey().destination()))
                .filter(entry -> entry.getValue().source() == RoutingSource.PROVIDER)
                .count();
        assertThat(measured).isEqualTo(90);
    }
}
