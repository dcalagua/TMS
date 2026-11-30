package com.ebim.tms.planning.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Where a vehicle "would be" along its stop sequence, for the demo position simulator only
 * (ADR-033 section 6). A pure function with no idea a database exists.
 *
 * <p>The rule is the one a viewer expects from a demo and no more: the vehicle leaves the last
 * place it finished (the origin at departure, or the last resolved stop when the driver left it),
 * drives a straight line towards the next unresolved stop at a constant speed, and <b>waits just
 * short of it</b> - because arriving is something a person records ("Llegué"), never something a
 * position decides (ADR-007). Once the stop is marked arrived, the vehicle stands on it; once it is
 * completed, it drives on to the next one.
 */
public final class SimulatedRoute {

    /** How close to the next stop the vehicle waits, as a fraction of the leg. */
    static final double HOVER_FRACTION = 0.97;

    private static final double EARTH_RADIUS_KM = 6371.0088;

    private SimulatedRoute() {
    }

    /**
     * A place on the route.
     *
     * @param resolved a stop already served (or skipped/failed), or the origin
     * @param atStop   the vehicle has arrived here and not left yet
     * @param leftAt   when the vehicle left it; null when unknown
     */
    public record Waypoint(double latitude, double longitude, boolean resolved, boolean atStop,
            OffsetDateTime leftAt) {
    }

    public record Fix(BigDecimal latitude, BigDecimal longitude, BigDecimal headingDegrees, BigDecimal speedKph) {
    }

    public static Optional<Fix> positionAt(List<Waypoint> route, OffsetDateTime now, double speedKph) {
        if (route == null || route.isEmpty()) {
            return Optional.empty();
        }
        int next = -1;
        for (int i = 0; i < route.size(); i++) {
            if (!route.get(i).resolved()) {
                next = i;
                break;
            }
        }
        if (next == -1) {
            // Every stop resolved: parked at the last one until the office closes the trip.
            Waypoint last = route.getLast();
            return Optional.of(fix(last.latitude(), last.longitude(), 0, 0));
        }
        Waypoint target = route.get(next);
        if (target.atStop()) {
            return Optional.of(fix(target.latitude(), target.longitude(), 0, 0));
        }
        if (next == 0) {
            // Nowhere to start from (no origin with coordinates): no point rather than an invented one.
            return Optional.empty();
        }
        Waypoint from = route.get(next - 1);
        double legKm = distanceKm(from.latitude(), from.longitude(), target.latitude(), target.longitude());
        double heading = bearing(from.latitude(), from.longitude(), target.latitude(), target.longitude());
        if (legKm < 0.001 || from.leftAt() == null) {
            return Optional.of(fix(from.latitude(), from.longitude(), heading, 0));
        }
        double hours = Math.max(0, Duration.between(from.leftAt(), now).toMillis()) / 3_600_000.0;
        double fraction = Math.min(HOVER_FRACTION, speedKph * hours / legKm);
        boolean moving = fraction < HOVER_FRACTION;
        double latitude = from.latitude() + (target.latitude() - from.latitude()) * fraction;
        double longitude = from.longitude() + (target.longitude() - from.longitude()) * fraction;
        return Optional.of(fix(latitude, longitude, heading, moving ? speedKph : 0));
    }

    static double distanceKm(double lat1, double lon1, double lat2, double lon2) {
        double phi1 = Math.toRadians(lat1);
        double phi2 = Math.toRadians(lat2);
        double deltaPhi = Math.toRadians(lat2 - lat1);
        double deltaLambda = Math.toRadians(lon2 - lon1);
        double a = Math.sin(deltaPhi / 2) * Math.sin(deltaPhi / 2)
                + Math.cos(phi1) * Math.cos(phi2) * Math.sin(deltaLambda / 2) * Math.sin(deltaLambda / 2);
        return EARTH_RADIUS_KM * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    /** Initial bearing in [0, 360). */
    static double bearing(double lat1, double lon1, double lat2, double lon2) {
        double phi1 = Math.toRadians(lat1);
        double phi2 = Math.toRadians(lat2);
        double deltaLambda = Math.toRadians(lon2 - lon1);
        double y = Math.sin(deltaLambda) * Math.cos(phi2);
        double x = Math.cos(phi1) * Math.sin(phi2) - Math.sin(phi1) * Math.cos(phi2) * Math.cos(deltaLambda);
        double degrees = (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
        return degrees >= 359.995 ? 0 : degrees;
    }

    private static Fix fix(double latitude, double longitude, double heading, double speed) {
        return new Fix(BigDecimal.valueOf(latitude).setScale(6, RoundingMode.HALF_UP),
                BigDecimal.valueOf(longitude).setScale(6, RoundingMode.HALF_UP),
                BigDecimal.valueOf(heading).setScale(2, RoundingMode.HALF_UP).min(new BigDecimal("359.99")),
                BigDecimal.valueOf(Math.min(speed, 400)).setScale(2, RoundingMode.HALF_UP));
    }
}
