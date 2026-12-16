package com.ebim.tms.routing.application.port;

import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.RouteGeometryPort.RouteGeometry;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.TravelEstimate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A thing that can measure a road (migration V38).
 *
 * <p>The seam a real routing service plugs into. {@code LocalGeodesicRoutingProvider} is the only
 * implementation that ships, and it is not a stub: it produces a usable estimate from the
 * coordinates alone and says so through {@link com.ebim.tms.shared.reference.RoutingSource#FALLBACK}.
 *
 * <p><b>No vendor adapter in V1</b>, and that follows ADR-007's precedent for tracking rather than
 * being an oversight. Writing one against a specific mapping service needs a concrete customer
 * requirement, an API key held somewhere real, and a decision about what a per-request cost is
 * worth. What this interface guarantees is that writing it later changes this package and nothing
 * else: {@code RoutingService} already caches, times, counts and falls back around whatever sits
 * here.
 *
 * <p><b>ADR-010 addendum (2026-11-30):</b> one road adapter now ships, {@code OsrmRoutingProvider},
 * selected by {@code tms.routing.provider=OSRM} and off by default. It talks to an OSRM server the
 * deployment runs itself - no API key, no per-request cost - which is what removed the objection
 * above. A Google or HERE adapter is one more subclass of {@code RemoteRoutingProviderSupport}.
 *
 * <p><b>Implementations must not throw.</b> A provider that is unreachable, slow or rate-limited
 * returns {@link Optional#empty()} and lets {@code RoutingService} fall back. Routing informs
 * decisions and never blocks one - the same rule ADR-007 states for positions. An implementation
 * that lets an exception escape is caught and counted anyway, but returning empty is what lets it
 * say "I could not" without the cost of a stack trace on the hot path.
 */
public interface RoutingProviderPort {

    /**
     * A stable name recorded on every estimate this produces, so a figure can be traced back to
     * what made it after the configuration has changed.
     */
    String name();

    /**
     * Whether this adapter can be asked right now - configuration present, circuit closed.
     * Checked before {@link #estimate} so an unconfigured provider costs nothing per call.
     */
    boolean isAvailable();

    /** The leg, or empty if this adapter could not produce one. Never throws for a routing failure. */
    Optional<TravelEstimate> estimate(GeoPoint origin, GeoPoint destination);

    /**
     * Every origin against every destination in as few calls as the provider allows (ADR-010
     * addendum). A road service answers an N x M table in one request where N x M route requests
     * would cost N x M round trips - the difference between a route optimiser that runs and one
     * that times out.
     *
     * <p>Same contract as {@link #estimate}: never throws; a pair the provider could not measure
     * is simply absent, and {@code RoutingService} falls back to the local estimate for it. The
     * diagonal (a point against itself) need not be answered. The default asks leg by leg, which
     * is correct for any adapter and efficient for none; a road adapter overrides it.
     */
    default Map<RoutingPort.Leg, TravelEstimate> matrix(List<GeoPoint> origins, List<GeoPoint> destinations) {
        Map<RoutingPort.Leg, TravelEstimate> answers = new LinkedHashMap<>();
        for (GeoPoint origin : origins) {
            for (GeoPoint destination : destinations) {
                if (origin == null || destination == null || origin.sameAs(destination)) {
                    continue;
                }
                try {
                    estimate(origin, destination)
                            .ifPresent(answer -> answers.put(new RoutingPort.Leg(origin, destination), answer));
                } catch (RuntimeException failed) {
                    // The contract says adapters do not throw; this default keeps it for one that does.
                }
            }
        }
        return answers;
    }

    /**
     * The road line through {@code waypoints}, for a map (ADR-045). Empty by default: a provider that
     * does not draw roads - the local estimator - has nothing to draw, and that is an answer, not a
     * failure. Same contract as {@link #estimate}: never throws.
     */
    default Optional<RouteGeometry> geometry(List<GeoPoint> waypoints) {
        return Optional.empty();
    }
}
