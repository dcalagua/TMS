package com.ebim.tms.routing.application;

import com.ebim.tms.routing.domain.RoutingProviderAdapter;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.RouteGeometryPort;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * {@link RouteGeometryPort}: asks the configured road provider for the street line through a trip's
 * points, for the driver's map (ADR-045).
 *
 * <p><b>No vendor beyond the one configured.</b> The adapters are the routing chain's own
 * ({@code tms.routing.provider}); the local estimator draws nothing, so with the default
 * {@code GEODESIC} no point leaves the deployment and the answer is empty.
 *
 * <p><b>A small cache in memory</b>, not a table: a line is display-only, cheap to ask again, and a
 * driver opening the map every few minutes would otherwise ask OSRM for the same trip each time. At most
 * {@link #MAX_ENTRIES} lines, each for {@link #TTL}, keyed by company, provider and the exact points -
 * so a reordered trip is a different key, and nothing of one tenant is served to another. Empty answers
 * are not cached: a provider back from an outage draws on the next request.
 */
@Service
public class RouteGeometryService implements RouteGeometryPort {

    static final int MAX_ENTRIES = 256;
    static final Duration TTL = Duration.ofHours(6);
    private static final String GEOMETRY_METRIC = "tms.routing.geometry.lookups";

    private record Key(UUID companyId, String provider, List<GeoPoint> waypoints) {
    }

    private record Entry(RouteGeometry geometry, Instant expiresAt) {
    }

    private final List<RoutingProviderAdapter> adapters;
    private final MeterRegistry meterRegistry;
    private final Clock clock;
    private final Map<Key, Entry> cache = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, Entry> eldest) {
            return size() > MAX_ENTRIES;
        }
    };

    public RouteGeometryService(List<RoutingProviderAdapter> adapters, MeterRegistry meterRegistry, Clock clock) {
        this.adapters = List.copyOf(adapters);
        this.meterRegistry = meterRegistry;
        this.clock = clock;
    }

    @Override
    public Optional<RouteGeometry> roadGeometry(UUID companyId, List<GeoPoint> waypoints) {
        if (waypoints == null || waypoints.size() < 2 || waypoints.stream().anyMatch(point -> point == null)) {
            return Optional.empty();
        }
        List<GeoPoint> points = List.copyOf(waypoints);
        for (RoutingProviderAdapter adapter : adapters) {
            if (!adapter.isAvailable()) {
                continue;
            }
            Key key = new Key(companyId, adapter.name(), points);
            Instant now = clock.instant();
            synchronized (cache) {
                Entry hit = cache.get(key);
                if (hit != null && hit.expiresAt().isAfter(now)) {
                    count("cache");
                    return Optional.of(hit.geometry());
                }
            }
            Optional<RouteGeometry> drawn;
            try {
                drawn = adapter.geometry(points);
            } catch (RuntimeException failed) {
                // The contract says adapters do not throw; a map is never worth a failed request.
                drawn = Optional.empty();
            }
            if (drawn != null && drawn.isPresent()) {
                synchronized (cache) {
                    cache.put(key, new Entry(drawn.get(), now.plus(TTL)));
                }
                count("provider");
                return drawn;
            }
        }
        count("none");
        return Optional.empty();
    }

    private void count(String outcome) {
        Counter.builder(GEOMETRY_METRIC).tag("outcome", outcome).register(meterRegistry).increment();
    }
}
