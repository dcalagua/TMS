package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.EnRoutePlanner.StopState;
import com.ebim.tms.planning.domain.StopExecutionStatus;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.RoutingSource;
import com.ebim.tms.shared.reference.TravelEstimate;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Places on a line, as in {@code JspritRouteSequenceOptimizerTest}: kilometre {@code x} is longitude
 * {@code x / 100} on the equator, and the fake router drives one kilometre a minute - so every figure
 * in a test can be checked by hand.
 */
final class DynamicPlanningFixtures {

    static final ZoneId ZONE = ZoneOffset.UTC;
    static final OffsetDateTime NINE = OffsetDateTime.of(2026, 11, 30, 9, 0, 0, 0, ZoneOffset.UTC);

    final Map<UUID, MasterReference> places = new HashMap<>();
    final Map<UUID, Integer> service = new HashMap<>();
    final Map<UUID, RouteFrame.Window> windows = new HashMap<>();

    UUID place(String name, double km) {
        UUID id = UUID.randomUUID();
        places.put(id, new MasterReference(id, name, name, BigDecimal.ZERO, longitude(km), null));
        return id;
    }

    UUID place(String name, double km, LocalTime opens, LocalTime closes) {
        UUID id = place(name, km);
        windows.put(id, new RouteFrame.Window(opens, closes));
        return id;
    }

    static BigDecimal longitude(double km) {
        return BigDecimal.valueOf(km / 100.0).setScale(6, java.math.RoundingMode.HALF_UP);
    }

    static GeoPoint at(double km) {
        return new GeoPoint(BigDecimal.ZERO, longitude(km));
    }

    static TravelEstimate drive(GeoPoint from, GeoPoint to) {
        double km = Math.abs(from.longitudeDegrees() - to.longitudeDegrees()) * 100.0;
        return TravelEstimate.computed(BigDecimal.valueOf(km).setScale(3, java.math.RoundingMode.HALF_UP),
                Duration.ofMinutes(Math.round(km)), "TEST", RoutingSource.PROVIDER, NINE);
    }

    static VehicleStart startAt(double km, OffsetDateTime at) {
        GeoPoint point = at(km);
        return new VehicleStart(VehicleStart.Source.LIVE_POSITION, point, point.latitude(), point.longitude(), null,
                at, at, true);
    }

    RouteFrame frame(VehicleStart start) {
        return new RouteFrame(start, ZONE, places, service, windows, DynamicPlanningFixtures::drive);
    }

    static StopState stop(UUID destination, int sequence, StopExecutionStatus status) {
        return new StopState(UUID.randomUUID(), destination, sequence, status, null, null);
    }

    static List<UUID> ids(UUID... ids) {
        return List.of(ids);
    }
}
