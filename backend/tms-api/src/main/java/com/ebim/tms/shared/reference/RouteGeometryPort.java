package com.ebim.tms.shared.reference;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The line a vehicle drives through a list of points, along the streets, for a map (ADR-045).
 *
 * <p><b>Optional by design.</b> Only a road provider can draw it (OSRM, ADR-010 addendum); with the
 * default local estimator there is no road to draw and the answer is empty, which a map renders as
 * straight dashed lines labelled as such. Kilometres and ETAs never come from here - they come from
 * {@link RoutingPort}, with their provenance - and turn-by-turn navigation is delegated to Google Maps
 * or Waze. So a missing geometry costs a prettier line and nothing else.
 *
 * <p>Same rule as {@link RoutingPort}: <b>never throws</b>. A provider down, slow or unable to route
 * answers empty. The points are sent only to the routing provider the deployment configured, never to
 * a third party it did not.
 */
public interface RouteGeometryPort {

    /**
     * The road line through {@code waypoints}, in order, or empty when no road provider can draw it.
     * Fewer than two points, or a point without coordinates, is empty too.
     */
    Optional<RouteGeometry> roadGeometry(UUID companyId, List<GeoPoint> waypoints);

    /**
     * An encoded polyline (Google's algorithm) at {@code precision} decimal places - OSRM's
     * {@code polyline6} is precision 6 - and the provider that drew it.
     */
    record RouteGeometry(String encodedPolyline, int precision, String provider) {

        public RouteGeometry {
            if (encodedPolyline == null || encodedPolyline.isEmpty()) {
                throw new IllegalArgumentException("a geometry needs a polyline");
            }
        }
    }
}
