package com.ebim.tms.routing.infrastructure;

import com.ebim.tms.routing.application.port.RoutingProviderPort;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.RouteGeometryPort.RouteGeometry;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.TravelEstimate;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What every road-service adapter shares (ADR-010 addendum): the never-throw contract and a small
 * circuit breaker. OSRM is the first subclass; a Google Routes or HERE adapter is the next one and
 * implements only {@link #isConfigured}, {@link #fetchRoute} and {@link #fetchMatrix}.
 *
 * <p><b>The circuit breaker.</b> After {@code failureThreshold} consecutive failures the adapter
 * reports itself unavailable for {@code cooldown}, so {@code RoutingService} goes straight to the
 * local estimate instead of paying a connection timeout per leg while the road service is down. The
 * first call after the cooldown is the probe: it succeeds and closes the circuit, or fails and opens
 * it again. A provider that answers "there is no road between these points" has not failed - that is
 * an answer, and it resets the count like any other.
 *
 * <p>Deliberately not a library (Resilience4j): two fields and a clock are the whole requirement,
 * and a dependency for them would be the larger change.
 */
public abstract class RemoteRoutingProviderSupport implements RoutingProviderPort {

    private static final Logger log = LoggerFactory.getLogger(RemoteRoutingProviderSupport.class);

    private final int failureThreshold;
    private final Duration cooldown;
    private final Clock clock;
    private final AtomicInteger consecutiveFailures = new AtomicInteger();
    private volatile Instant openUntil = Instant.MIN;

    protected RemoteRoutingProviderSupport(int failureThreshold, Duration cooldown, Clock clock) {
        this.failureThreshold = Math.max(1, failureThreshold);
        this.cooldown = cooldown == null || cooldown.isNegative() ? Duration.ZERO : cooldown;
        this.clock = clock;
    }

    /** Whether the deployment configured this provider at all - a base URL, a key. */
    protected abstract boolean isConfigured();

    /** One leg. Empty for "no road"; throws for anything that is a failure of the service. */
    protected abstract Optional<TravelEstimate> fetchRoute(GeoPoint origin, GeoPoint destination) throws Exception;

    /** The table. Absent pairs for "no road"; throws for a failure of the service. */
    protected abstract Map<RoutingPort.Leg, TravelEstimate> fetchMatrix(List<GeoPoint> origins,
            List<GeoPoint> destinations) throws Exception;

    @Override
    public final boolean isAvailable() {
        return isConfigured() && !clock.instant().isBefore(openUntil);
    }

    @Override
    public final Optional<TravelEstimate> estimate(GeoPoint origin, GeoPoint destination) {
        try {
            Optional<TravelEstimate> answer = fetchRoute(origin, destination);
            succeeded();
            return answer == null ? Optional.empty() : answer;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception failed) {
            failed(failed);
            return Optional.empty();
        }
    }

    @Override
    public final Map<RoutingPort.Leg, TravelEstimate> matrix(List<GeoPoint> origins, List<GeoPoint> destinations) {
        if (origins.isEmpty() || destinations.isEmpty()) {
            return Map.of();
        }
        try {
            Map<RoutingPort.Leg, TravelEstimate> answer = fetchMatrix(origins, destinations);
            succeeded();
            return answer == null ? Map.of() : answer;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Map.of();
        } catch (Exception failed) {
            failed(failed);
            return Map.of();
        }
    }

    /**
     * The road line through the waypoints (ADR-045). Empty for "no road"; throws for a failure of the
     * service. Optional for a subclass: the default draws nothing.
     */
    protected Optional<RouteGeometry> fetchGeometry(List<GeoPoint> waypoints) throws Exception {
        return Optional.empty();
    }

    /** {@link #fetchGeometry} under the same never-throw contract and the same circuit breaker. */
    @Override
    public final Optional<RouteGeometry> geometry(List<GeoPoint> waypoints) {
        if (waypoints == null || waypoints.size() < 2) {
            return Optional.empty();
        }
        try {
            Optional<RouteGeometry> answer = fetchGeometry(waypoints);
            succeeded();
            return answer == null ? Optional.empty() : answer;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception failed) {
            failed(failed);
            return Optional.empty();
        }
    }

    private void succeeded() {
        consecutiveFailures.set(0);
    }

    private void failed(Exception failure) {
        int failures = consecutiveFailures.incrementAndGet();
        // The exception class and message, never a URL with coordinates in it: those are a tenant's
        // master data and do not belong in a shared log.
        log.warn("Routing provider {} failed ({} in a row): {}", name(), failures,
                failure.getClass().getSimpleName());
        if (failures >= failureThreshold) {
            openUntil = clock.instant().plus(cooldown);
            consecutiveFailures.set(0);
            log.warn("Routing provider {} is unavailable for {}; local estimates are used meanwhile.",
                    name(), cooldown);
        }
    }
}
