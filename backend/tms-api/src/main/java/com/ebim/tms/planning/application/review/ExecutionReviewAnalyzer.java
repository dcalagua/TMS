package com.ebim.tms.planning.application.review;

import com.ebim.tms.planning.domain.ExecutionFindingSeverity;
import com.ebim.tms.planning.domain.ExecutionFindingType;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.ReportedPosition;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Reads how a trip ran (ADR-047): the GPS track against the places it should have been, and the stop
 * times against the plan. Pure - no Spring, no database - so every rule is tested on its own.
 *
 * <p>What it finds, each informative only (ADR-007: nothing here moves a trip, a stop or an order):
 *
 * <ul>
 *   <li>{@code LONG_STOP} - the vehicle stayed within {@code stationaryRadiusM} for at least
 *       {@code longStopMinutes} somewhere that is neither the origin nor one of the trip's stops;</li>
 *   <li>{@code SLOW_MOVEMENT} - it moved, but slower than {@code slowSpeedKph} for at least
 *       {@code slowMinutes} away from its places: congestion, probably;</li>
 *   <li>{@code CUSTOMER_WAIT} - between «Llegué» and the stop's completion took longer than the stop's
 *       planned service time plus {@code waitToleranceMinutes};</li>
 *   <li>{@code DEPOT_DELAY} - it left later than planned by more than {@code depotToleranceMinutes};</li>
 *   <li>{@code OUT_OF_SEQUENCE} - a stop was reached before a stop planned ahead of it;</li>
 *   <li>{@code ARRIVAL_NOT_MARKED} - the GPS was at a stop for at least {@code minutesAtStopToCount} and
 *       nobody pressed «Llegué»;</li>
 *   <li>{@code LOCATION_MISMATCH} - «Llegué» was pressed more than {@code locationMismatchM} away from the
 *       stored location of the customer: the location probably needs correcting.</li>
 * </ul>
 *
 * <p>The GPS-based findings are only as good as the track: {@link GpsQuality} says how much of the trip
 * the positions cover, and the screens say so.
 */
public final class ExecutionReviewAnalyzer {

    /** Bumped when a rule changes, so a stored review says which rules made it. */
    public static final int VERSION = 1;

    private static final double EARTH_RADIUS_M = 6_371_008.8;
    /** A stationary episode at least this long is a stop; a shorter one is part of slow traffic. */
    static final int PARKED_MINUTES = 5;

    private ExecutionReviewAnalyzer() {
    }

    /** The thresholds (deployment configuration, {@code tms.execution-review.*}). */
    public record Thresholds(int longStopMinutes, int stationaryRadiusM, double slowSpeedKph, int slowMinutes,
            int waitToleranceMinutes, int depotToleranceMinutes, int locationMismatchM, int defaultGeofenceM,
            int gpsGapMinutes, int minutesAtStopToCount) {

        public static Thresholds defaults() {
            return new Thresholds(15, 100, 10.0, 15, 10, 15, 200, 150, 10, 3);
        }
    }

    /** A place the trip should be at, with the radius that counts as "there". */
    public record Place(UUID locationId, String name, GeoPoint point, int geofenceRadiusM) {
    }

    /** One stop as planned and as executed. */
    public record StopFacts(UUID stopId, int sequence, Place place, Integer plannedServiceMinutes,
            OffsetDateTime actualArrivalAt, OffsetDateTime actualDepartureAt, String executionStatus,
            GeoPoint arrivalPosition) {
    }

    /** What the analysis needs about the trip. */
    public record TripFacts(UUID tripId, OffsetDateTime plannedDepartureAt, OffsetDateTime actualDepartureAt,
            OffsetDateTime actualCompletionAt, Place origin, List<StopFacts> stops) {
    }

    public enum GpsQuality {
        COMPLETE, PARTIAL, NONE
    }

    public record Coverage(GpsQuality quality, int positionCount, BigDecimal coveragePct, Integer largestGapMinutes) {
    }

    public record Finding(ExecutionFindingType type, ExecutionFindingSeverity severity, UUID stopId,
            Integer stopSequence, UUID locationId, String locationName, OffsetDateTime startedAt,
            OffsetDateTime endedAt, BigDecimal durationMinutes, BigDecimal latitude, BigDecimal longitude,
            Integer distanceM, BigDecimal expectedMinutes, BigDecimal actualMinutes, Map<String, Object> detail) {
    }

    public record Result(Coverage coverage, List<Finding> findings) {
    }

    /**
     * @param positions the trip's GPS track, any order
     * @param now the end of the window for a trip still on the road
     */
    public static Result analyze(TripFacts trip, List<ReportedPosition> positions, OffsetDateTime now,
            Thresholds thresholds) {
        List<ReportedPosition> track = positions.stream()
                .filter(p -> p.latitude() != null && p.longitude() != null && p.occurredAt() != null)
                .sorted(Comparator.comparing(ReportedPosition::occurredAt))
                .toList();
        OffsetDateTime windowStart = trip.actualDepartureAt() != null ? trip.actualDepartureAt()
                : track.isEmpty() ? null : track.get(0).occurredAt();
        OffsetDateTime windowEnd = trip.actualCompletionAt() != null ? trip.actualCompletionAt() : now;
        List<ReportedPosition> inWindow = windowStart == null ? track : track.stream()
                .filter(p -> !p.occurredAt().isBefore(windowStart.minusMinutes(30))
                        && !p.occurredAt().isAfter(windowEnd))
                .toList();

        List<Finding> findings = new ArrayList<>();
        depotDelay(trip, thresholds).ifPresent(findings::add);
        findings.addAll(customerWaits(trip, thresholds));
        findings.addAll(outOfSequence(trip));
        findings.addAll(locationMismatches(trip, thresholds));
        List<Episode> stationary = stationaryEpisodes(inWindow, thresholds);
        findings.addAll(longStops(trip, stationary, windowEnd, trip.actualCompletionAt() == null, thresholds));
        findings.addAll(arrivalsNotMarked(trip, inWindow, thresholds));
        findings.addAll(slowMovement(trip, inWindow, stationary, thresholds));
        findings.sort(Comparator.comparing(Finding::startedAt));
        return new Result(coverage(inWindow, windowStart, windowEnd, thresholds), List.copyOf(findings));
    }

    // ---------------------------------------------------------------------------------------------
    // Coverage
    // ---------------------------------------------------------------------------------------------

    static Coverage coverage(List<ReportedPosition> track, OffsetDateTime start, OffsetDateTime end,
            Thresholds thresholds) {
        if (track.size() < 2 || start == null || end == null || !end.isAfter(start)) {
            return new Coverage(GpsQuality.NONE, track.size(), track.isEmpty() ? null : BigDecimal.ZERO, null);
        }
        long window = Duration.between(start, end).toSeconds();
        long covered = 0;
        long largestGap = Duration.between(start, track.get(0).occurredAt()).toSeconds();
        long gapLimit = thresholds.gpsGapMinutes() * 60L;
        for (int i = 1; i < track.size(); i++) {
            long gap = Duration.between(track.get(i - 1).occurredAt(), track.get(i).occurredAt()).toSeconds();
            largestGap = Math.max(largestGap, gap);
            if (gap <= gapLimit) {
                covered += gap;
            }
        }
        largestGap = Math.max(largestGap, Duration.between(track.get(track.size() - 1).occurredAt(), end).toSeconds());
        double pct = window <= 0 ? 0 : Math.min(100.0, 100.0 * covered / window);
        GpsQuality quality = pct >= 70.0 ? GpsQuality.COMPLETE : GpsQuality.PARTIAL;
        return new Coverage(quality, track.size(), BigDecimal.valueOf(pct).setScale(2, RoundingMode.HALF_UP),
                (int) Math.max(0, largestGap / 60));
    }

    // ---------------------------------------------------------------------------------------------
    // Rules from the stop times
    // ---------------------------------------------------------------------------------------------

    static java.util.Optional<Finding> depotDelay(TripFacts trip, Thresholds thresholds) {
        if (trip.plannedDepartureAt() == null || trip.actualDepartureAt() == null) {
            return java.util.Optional.empty();
        }
        long late = Duration.between(trip.plannedDepartureAt(), trip.actualDepartureAt()).toMinutes();
        if (late <= thresholds.depotToleranceMinutes()) {
            return java.util.Optional.empty();
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("plannedDepartureAt", trip.plannedDepartureAt().toString());
        detail.put("actualDepartureAt", trip.actualDepartureAt().toString());
        Place origin = trip.origin();
        return java.util.Optional.of(new Finding(ExecutionFindingType.DEPOT_DELAY, ExecutionFindingSeverity.WARNING,
                null, null, origin == null ? null : origin.locationId(), origin == null ? null : origin.name(),
                trip.plannedDepartureAt(), trip.actualDepartureAt(), minutes(late * 60),
                origin == null || origin.point() == null ? null : origin.point().latitude(),
                origin == null || origin.point() == null ? null : origin.point().longitude(), null,
                BigDecimal.ZERO, minutes(late * 60), detail));
    }

    static List<Finding> customerWaits(TripFacts trip, Thresholds thresholds) {
        List<Finding> found = new ArrayList<>();
        for (StopFacts stop : trip.stops()) {
            if (stop.actualArrivalAt() == null || stop.actualDepartureAt() == null
                    || stop.plannedServiceMinutes() == null) {
                continue;
            }
            long seconds = Duration.between(stop.actualArrivalAt(), stop.actualDepartureAt()).toSeconds();
            if (seconds <= (stop.plannedServiceMinutes() + (long) thresholds.waitToleranceMinutes()) * 60) {
                continue;
            }
            found.add(new Finding(ExecutionFindingType.CUSTOMER_WAIT, ExecutionFindingSeverity.WARNING, stop.stopId(),
                    stop.sequence(), placeId(stop), placeName(stop), stop.actualArrivalAt(), stop.actualDepartureAt(),
                    minutes(seconds), lat(stop), lon(stop), null,
                    BigDecimal.valueOf(stop.plannedServiceMinutes()).setScale(1), minutes(seconds), Map.of()));
        }
        return found;
    }

    static List<Finding> outOfSequence(TripFacts trip) {
        List<StopFacts> reached = trip.stops().stream().filter(stop -> stop.actualArrivalAt() != null)
                .sorted(Comparator.comparing(StopFacts::actualArrivalAt)).toList();
        List<Finding> found = new ArrayList<>();
        for (int order = 0; order < reached.size(); order++) {
            StopFacts stop = reached.get(order);
            boolean overtook = reached.subList(order + 1, reached.size()).stream()
                    .anyMatch(later -> later.sequence() < stop.sequence());
            if (!overtook) {
                continue;
            }
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("plannedSequence", stop.sequence());
            detail.put("actualOrder", order + 1);
            found.add(new Finding(ExecutionFindingType.OUT_OF_SEQUENCE, ExecutionFindingSeverity.INFO, stop.stopId(),
                    stop.sequence(), placeId(stop), placeName(stop), stop.actualArrivalAt(), null, null, lat(stop),
                    lon(stop), null, null, null, detail));
        }
        return found;
    }

    static List<Finding> locationMismatches(TripFacts trip, Thresholds thresholds) {
        List<Finding> found = new ArrayList<>();
        for (StopFacts stop : trip.stops()) {
            if (stop.arrivalPosition() == null || stop.place() == null || stop.place().point() == null) {
                continue;
            }
            double distance = meters(stop.arrivalPosition(), stop.place().point());
            if (distance <= thresholds.locationMismatchM()) {
                continue;
            }
            found.add(new Finding(ExecutionFindingType.LOCATION_MISMATCH, ExecutionFindingSeverity.WARNING,
                    stop.stopId(), stop.sequence(), placeId(stop), placeName(stop),
                    stop.actualArrivalAt() == null ? trip.actualDepartureAt() : stop.actualArrivalAt(), null, null,
                    stop.arrivalPosition().latitude(), stop.arrivalPosition().longitude(), (int) Math.round(distance),
                    null, null, Map.of()));
        }
        return found;
    }

    // ---------------------------------------------------------------------------------------------
    // Rules from the GPS track
    // ---------------------------------------------------------------------------------------------

    /** A run of positions that stayed within the stationary radius of its first one. */
    record Episode(int from, int to, OffsetDateTime start, OffsetDateTime end, double latitude, double longitude) {

        long seconds() {
            return Duration.between(start, end).toSeconds();
        }
    }

    static List<Episode> stationaryEpisodes(List<ReportedPosition> track, Thresholds thresholds) {
        List<Episode> episodes = new ArrayList<>();
        int i = 0;
        while (i < track.size()) {
            ReportedPosition anchor = track.get(i);
            int j = i;
            while (j + 1 < track.size() && meters(anchor, track.get(j + 1)) <= thresholds.stationaryRadiusM()) {
                j++;
            }
            if (j > i) {
                double latitude = 0;
                double longitude = 0;
                for (int k = i; k <= j; k++) {
                    latitude += track.get(k).latitude().doubleValue();
                    longitude += track.get(k).longitude().doubleValue();
                }
                int count = j - i + 1;
                episodes.add(new Episode(i, j, anchor.occurredAt(), track.get(j).occurredAt(), latitude / count,
                        longitude / count));
            }
            i = j + 1;
        }
        return episodes;
    }

    static List<Finding> longStops(TripFacts trip, List<Episode> episodes, OffsetDateTime windowEnd,
            boolean onTheRoad, Thresholds thresholds) {
        List<Finding> found = new ArrayList<>();
        for (int index = 0; index < episodes.size(); index++) {
            Episode episode = episodes.get(index);
            boolean last = index == episodes.size() - 1;
            OffsetDateTime end = episode.end();
            boolean ongoing = false;
            // On the road, a vehicle still parked where it last reported has been there until now.
            if (onTheRoad && last && windowEnd != null && windowEnd.isAfter(end)
                    && Duration.between(end, windowEnd).toMinutes() <= thresholds.gpsGapMinutes()) {
                end = windowEnd;
                ongoing = true;
            }
            long seconds = Duration.between(episode.start(), end).toSeconds();
            if (seconds < thresholds.longStopMinutes() * 60L) {
                continue;
            }
            GeoPoint where = GeoPoint.of(BigDecimal.valueOf(episode.latitude()), BigDecimal.valueOf(episode.longitude()));
            if (atKnownPlace(trip, where, thresholds)) {
                continue;
            }
            Map<String, Object> detail = new LinkedHashMap<>();
            if (ongoing) {
                detail.put("ongoing", true);
            }
            found.add(new Finding(ExecutionFindingType.LONG_STOP, ExecutionFindingSeverity.WARNING, null, null, null,
                    null, episode.start(), end, minutes(seconds), scale(episode.latitude()), scale(episode.longitude()),
                    null, null, minutes(seconds), detail));
        }
        return found;
    }

    static List<Finding> arrivalsNotMarked(TripFacts trip, List<ReportedPosition> track, Thresholds thresholds) {
        List<Finding> found = new ArrayList<>();
        for (StopFacts stop : trip.stops()) {
            if (stop.actualArrivalAt() != null || stop.place() == null || stop.place().point() == null) {
                continue;
            }
            int radius = radius(stop.place(), thresholds);
            OffsetDateTime first = null;
            OffsetDateTime last = null;
            for (ReportedPosition position : track) {
                if (meters(position, stop.place().point()) <= radius) {
                    first = first == null ? position.occurredAt() : first;
                    last = position.occurredAt();
                }
            }
            if (first == null || Duration.between(first, last).toMinutes() < thresholds.minutesAtStopToCount()) {
                continue;
            }
            long seconds = Duration.between(first, last).toSeconds();
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("minutesInsideGeofence", seconds / 60);
            found.add(new Finding(ExecutionFindingType.ARRIVAL_NOT_MARKED, ExecutionFindingSeverity.INFO, stop.stopId(),
                    stop.sequence(), placeId(stop), placeName(stop), first, last, minutes(seconds), lat(stop),
                    lon(stop), null, null, null, detail));
        }
        return found;
    }

    static List<Finding> slowMovement(TripFacts trip, List<ReportedPosition> track, List<Episode> stationary,
            Thresholds thresholds) {
        // Only a real stop interrupts a slow run: crawling at 3 km/h also stays inside the stationary
        // radius for a couple of minutes, and that is congestion, not parking.
        boolean[] parked = new boolean[track.size()];
        for (Episode episode : stationary) {
            if (episode.seconds() < PARKED_MINUTES * 60L) {
                continue;
            }
            for (int k = episode.from(); k <= episode.to(); k++) {
                parked[k] = true;
            }
        }
        List<Finding> found = new ArrayList<>();
        int runStart = -1;
        double runMeters = 0;
        for (int i = 1; i <= track.size(); i++) {
            boolean slowLeg = false;
            if (i < track.size()) {
                ReportedPosition a = track.get(i - 1);
                ReportedPosition b = track.get(i);
                long seconds = Duration.between(a.occurredAt(), b.occurredAt()).toSeconds();
                double distance = meters(a, b);
                double kph = seconds <= 0 ? Double.MAX_VALUE : distance / seconds * 3.6;
                slowLeg = !parked[i - 1] && !parked[i] && seconds > 0
                        && seconds <= thresholds.gpsGapMinutes() * 60L
                        && kph < thresholds.slowSpeedKph() && distance > 0
                        && !atKnownPlace(trip, point(b), thresholds);
                if (slowLeg) {
                    if (runStart < 0) {
                        runStart = i - 1;
                        runMeters = 0;
                    }
                    runMeters += distance;
                    continue;
                }
            }
            if (runStart >= 0) {
                ReportedPosition first = track.get(runStart);
                ReportedPosition end = track.get(i - 1);
                long seconds = Duration.between(first.occurredAt(), end.occurredAt()).toSeconds();
                if (seconds >= thresholds.slowMinutes() * 60L && runMeters > thresholds.stationaryRadiusM()) {
                    Map<String, Object> detail = new LinkedHashMap<>();
                    detail.put("averageSpeedKph", BigDecimal.valueOf(runMeters / seconds * 3.6)
                            .setScale(1, RoundingMode.HALF_UP));
                    detail.put("distanceKm", BigDecimal.valueOf(runMeters / 1000).setScale(2, RoundingMode.HALF_UP));
                    ReportedPosition middle = track.get((runStart + i - 1) / 2);
                    found.add(new Finding(ExecutionFindingType.SLOW_MOVEMENT, ExecutionFindingSeverity.INFO, null, null,
                            null, null, first.occurredAt(), end.occurredAt(), minutes(seconds), middle.latitude(),
                            middle.longitude(), null, null, minutes(seconds), detail));
                }
                runStart = -1;
            }
        }
        return found;
    }

    // ---------------------------------------------------------------------------------------------
    // Geometry and helpers
    // ---------------------------------------------------------------------------------------------

    /** Inside the origin's or any stop's geofence: a place the vehicle was meant to stop at. */
    static boolean atKnownPlace(TripFacts trip, GeoPoint where, Thresholds thresholds) {
        if (trip.origin() != null && trip.origin().point() != null
                && meters(where, trip.origin().point()) <= radius(trip.origin(), thresholds)) {
            return true;
        }
        return trip.stops().stream().anyMatch(stop -> stop.place() != null && stop.place().point() != null
                && meters(where, stop.place().point()) <= radius(stop.place(), thresholds));
    }

    private static int radius(Place place, Thresholds thresholds) {
        return place.geofenceRadiusM() > 0 ? place.geofenceRadiusM() : thresholds.defaultGeofenceM();
    }

    static double meters(ReportedPosition a, ReportedPosition b) {
        return haversine(a.latitude().doubleValue(), a.longitude().doubleValue(), b.latitude().doubleValue(),
                b.longitude().doubleValue());
    }

    static double meters(ReportedPosition a, GeoPoint b) {
        return haversine(a.latitude().doubleValue(), a.longitude().doubleValue(), b.latitude().doubleValue(),
                b.longitude().doubleValue());
    }

    static double meters(GeoPoint a, GeoPoint b) {
        return haversine(a.latitude().doubleValue(), a.longitude().doubleValue(), b.latitude().doubleValue(),
                b.longitude().doubleValue());
    }

    public static double haversine(double lat1, double lon1, double lat2, double lon2) {
        double phi1 = Math.toRadians(lat1);
        double phi2 = Math.toRadians(lat2);
        double dPhi = Math.toRadians(lat2 - lat1);
        double dLambda = Math.toRadians(lon2 - lon1);
        double h = Math.sin(dPhi / 2) * Math.sin(dPhi / 2)
                + Math.cos(phi1) * Math.cos(phi2) * Math.sin(dLambda / 2) * Math.sin(dLambda / 2);
        return 2 * EARTH_RADIUS_M * Math.asin(Math.min(1.0, Math.sqrt(h)));
    }

    private static GeoPoint point(ReportedPosition position) {
        return GeoPoint.of(position.latitude(), position.longitude());
    }

    private static BigDecimal minutes(long seconds) {
        return BigDecimal.valueOf(seconds).divide(BigDecimal.valueOf(60), 1, RoundingMode.HALF_UP);
    }

    private static BigDecimal scale(double coordinate) {
        return BigDecimal.valueOf(coordinate).setScale(6, RoundingMode.HALF_UP);
    }

    private static UUID placeId(StopFacts stop) {
        return stop.place() == null ? null : stop.place().locationId();
    }

    private static String placeName(StopFacts stop) {
        return stop.place() == null ? null : stop.place().name();
    }

    private static BigDecimal lat(StopFacts stop) {
        return stop.place() == null || stop.place().point() == null ? null : stop.place().point().latitude();
    }

    private static BigDecimal lon(StopFacts stop) {
        return stop.place() == null || stop.place().point() == null ? null : stop.place().point().longitude();
    }
}
