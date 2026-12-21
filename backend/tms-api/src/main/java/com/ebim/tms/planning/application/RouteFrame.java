package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.SequenceOptimizationView.Plan;
import com.ebim.tms.planning.application.SequenceOptimizationView.Provenance;
import com.ebim.tms.planning.application.SequenceOptimizationView.Stop;
import com.ebim.tms.planning.domain.EtaSource;
import com.ebim.tms.planning.domain.StopSchedule;
import com.ebim.tms.planning.domain.StopScheduleEngine;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.RoutingSource;
import com.ebim.tms.shared.reference.TravelEstimate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One vehicle's remaining route, measured from where it is now (ADR-037).
 *
 * <p>The same arithmetic as ADR-034's single-trip proposal - legs from {@code RoutingPort}, ETAs from
 * {@link StopScheduleEngine} - with one difference: the run starts at a {@link VehicleStart} and not
 * at the origin at the planned departure, so the stops already behind the vehicle are not part of it.
 *
 * <p>Pure: every input is given, nothing is looked up. {@code RouteFrameLoader} gathers the inputs;
 * tests build a frame by hand.
 */
final class RouteFrame {

    /** A service window, in the site's wall-clock time. Either end may be open. */
    record Window(LocalTime start, LocalTime end) {
        static final Window NONE = new Window(null, null);
    }

    /** Answers one leg, or null when it could not be measured. */
    @FunctionalInterface
    interface LegSource {
        TravelEstimate leg(GeoPoint from, GeoPoint to);
    }

    private final VehicleStart start;
    private final ZoneId zone;
    private final Map<UUID, MasterReference> places;
    private final Map<UUID, Integer> serviceMinutes;
    private final Map<UUID, Window> windows;
    private final LegSource legs;
    private boolean anyEstimated;
    private boolean anyMeasured;

    RouteFrame(VehicleStart start, ZoneId zone, Map<UUID, MasterReference> places, Map<UUID, Integer> serviceMinutes,
            Map<UUID, Window> windows, LegSource legs) {
        this.start = start;
        this.zone = zone;
        this.places = places;
        this.serviceMinutes = serviceMinutes;
        this.windows = windows;
        this.legs = legs;
    }

    VehicleStart start() {
        return start;
    }

    ZoneId zone() {
        return zone;
    }

    MasterReference place(UUID destinationId) {
        return places.get(destinationId);
    }

    GeoPoint pointOf(UUID destinationId) {
        MasterReference place = places.get(destinationId);
        return place == null ? null : GeoPoint.of(place.latitude(), place.longitude());
    }

    int serviceMinutesOf(UUID destinationId) {
        return serviceMinutes.getOrDefault(destinationId, 0);
    }

    Window windowOf(UUID destinationId) {
        return windows.getOrDefault(destinationId, Window.NONE);
    }

    /** The leg, a zero for two places at the same coordinates, or null when it was not measured. */
    TravelEstimate leg(GeoPoint from, GeoPoint to) {
        if (from == null || to == null) {
            return null;
        }
        if (from.sameAs(to)) {
            return TravelEstimate.computed(BigDecimal.ZERO, Duration.ZERO, "SAME_PLACE", RoutingSource.PROVIDER,
                    start.at());
        }
        TravelEstimate leg = legs.leg(from, to);
        if (leg != null) {
            if (leg.isEstimated()) {
                anyEstimated = true;
            } else {
                anyMeasured = true;
            }
        }
        return leg;
    }

    /** {@code ROAD} when every leg used came from a router, {@code ESTIMATE} when any was geodesic. */
    Provenance provenance() {
        if (anyEstimated) {
            return Provenance.ESTIMATE;
        }
        return anyMeasured ? Provenance.ROAD : Provenance.NONE;
    }

    /** The legs and the engine's schedule of {@code order}, before any of it is turned into a view. */
    private record Driven(List<StopSchedule> schedule, List<BigDecimal> legKm, List<Long> legMinutes, BigDecimal km,
            long driving) {
    }

    private Driven drive(List<UUID> order, int firstSequence) {
        List<StopScheduleEngine.Leg> scheduleLegs = new ArrayList<>(order.size());
        List<BigDecimal> legKm = new ArrayList<>(order.size());
        List<Long> legMinutes = new ArrayList<>(order.size());
        BigDecimal km = BigDecimal.ZERO;
        long driving = 0;
        GeoPoint from = start.point();
        int sequence = firstSequence;
        for (UUID destinationId : order) {
            GeoPoint to = pointOf(destinationId);
            TravelEstimate leg = leg(from, to);
            if (leg != null) {
                km = km.add(leg.distanceKm());
                driving += leg.travelMinutes();
            }
            legKm.add(leg == null ? null : leg.distanceKm());
            legMinutes.add(leg == null ? null : leg.travelMinutes());
            Window window = windowOf(destinationId);
            scheduleLegs.add(new StopScheduleEngine.Leg(sequence++,
                    leg == null ? null : leg.travelMinutes(),
                    leg == null ? null : leg.isEstimated() ? EtaSource.FALLBACK : EtaSource.MEASURED_ROUTE,
                    serviceMinutesOf(destinationId), window.start(), window.end()));
            // The vehicle carries on from where it is even when a leg could not be measured.
            if (to != null) {
                from = to;
            }
        }
        return new Driven(StopScheduleEngine.schedule(start.at(), zone, scheduleLegs), legKm, legMinutes, km, driving);
    }

    /**
     * Drives {@code order} from the vehicle's start and schedules it the way {@code StopEtaService} would.
     *
     * @param firstSequence the trip sequence the first of {@code order} will have - so the schedules can
     *                      be stamped on the stops and handed to the customer notices unchanged
     */
    Plan evaluate(List<UUID> order, int firstSequence) {
        Driven driven = drive(order, firstSequence);
        List<Stop> stops = new ArrayList<>(order.size());
        int violations = 0;
        int unscheduled = 0;
        OffsetDateTime end = null;
        for (int index = 0; index < order.size(); index++) {
            UUID destinationId = order.get(index);
            MasterReference place = places.get(destinationId);
            Window window = windowOf(destinationId);
            StopSchedule slot = driven.schedule().get(index);
            if (slot.missesWindow()) {
                violations++;
            }
            if (!slot.isScheduled()) {
                unscheduled++;
            } else {
                end = slot.departureAt();
            }
            stops.add(new Stop(firstSequence + index, destinationId,
                    place == null ? null : place.code(), place == null ? null : place.name(),
                    place == null ? null : place.latitude(), place == null ? null : place.longitude(),
                    window.start(), window.end(), driven.legKm().get(index), driven.legMinutes().get(index),
                    slot.arrivalAt(), slot.departureAt(), slot.waitMinutes(), slot.missesWindow()));
        }
        long total = end == null ? 0 : Math.max(0, Duration.between(start.at(), end).toMinutes());
        return new Plan(order, driven.km().setScale(3, RoundingMode.HALF_UP), driven.driving(), total, violations,
                unscheduled, stops);
    }

    /** The engine's schedules for {@code order}, sequence-numbered from {@code firstSequence}, to stamp. */
    List<StopSchedule> schedule(List<UUID> order, int firstSequence) {
        return drive(order, firstSequence).schedule();
    }
}
