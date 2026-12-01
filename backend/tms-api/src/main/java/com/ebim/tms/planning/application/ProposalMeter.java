package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.PlanningProposal.ProposedTrip;
import com.ebim.tms.shared.reference.PlannableOrder;
import com.ebim.tms.shared.reference.VehicleCapacityReference;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Measures any engine's proposal with one ruler (ADR-034).
 *
 * <p>{@code HEURISTIC_V1} reports no KPIs at all and {@code PLANNING_V2} measures its own, so
 * comparing engines on what they say about themselves compares two rulers as much as two plans.
 * This class drives every proposed trip from the origin through its {@code stopLocationIds} in the
 * order the engine wrote them, on the same {@link TravelMatrix}, with the same service times and
 * the same shift clock - so a difference in kilometres is a difference in the plans and in nothing
 * else.
 *
 * <p>The figures follow {@code PLANNING_V2}'s own definitions exactly: open routes (no return leg),
 * minutes are driving plus service, an order is late when the vehicle reaches its destination
 * after its requested window closes, and an unknown leg measures zero.
 */
final class ProposalMeter {

    private ProposalMeter() {
    }

    /** The KPIs of {@code trips} over {@code input}; {@code unplannedCount} is carried through. */
    static PlanningKpis measure(PlanningInput input, List<ProposedTrip> trips, int unplannedCount) {
        Map<UUID, VehicleCapacityReference> vehicles = new LinkedHashMap<>();
        input.vehicles().forEach(vehicle -> vehicles.put(vehicle.id(), vehicle));
        Map<UUID, PlannableOrder> orders = new LinkedHashMap<>();
        input.orders().forEach(order -> orders.put(order.id(), order));

        BigDecimal totalKm = BigDecimal.ZERO;
        long totalMinutes = 0;
        int plannedOrders = 0;
        int lateOrders = 0;
        Set<UUID> distinctVehicles = new HashSet<>();
        List<BigDecimal> weight = new ArrayList<>();
        List<BigDecimal> volume = new ArrayList<>();
        List<BigDecimal> pallets = new ArrayList<>();
        List<BigDecimal> floor = new ArrayList<>();
        List<BigDecimal> height = new ArrayList<>();

        for (ProposedTrip trip : trips) {
            distinctVehicles.add(trip.vehicleId());
            plannedOrders += trip.orderIds().size();

            Run run = drive(input, input.originOf(trip.vehicleId()), stopsOf(trip, orders));
            totalKm = totalKm.add(run.km());
            totalMinutes += run.minutes();
            for (UUID orderId : trip.orderIds()) {
                PlannableOrder order = orders.get(orderId);
                if (order == null || order.requestedWindowEnd() == null) {
                    continue;
                }
                Long arrival = run.arrivalByStop().get(order.destinationId());
                if (arrival != null && arrival > 0
                        && input.shift().clockAfter(arrival).isAfter(order.requestedWindowEnd())) {
                    lateOrders++;
                }
            }

            VehicleCapacityReference vehicle = vehicles.get(trip.vehicleId());
            if (vehicle != null) {
                CapacityLimits limits = CapacityLimits.of(vehicle);
                CapacityLoad load = trip.orderIds().stream().map(orders::get).filter(Objects::nonNull)
                        .map(order -> input.loadOn(order, order.pending(), limits))
                        .reduce(CapacityLoad.EMPTY, CapacityLoad::plus);
                weight.add(percent(load.weightKg(), vehicle.maxWeightKg()));
                volume.add(percent(load.volumeM3(), vehicle.maxVolumeM3()));
                pallets.add(percent(load.pallets(),
                        vehicle.maxPallets() == null ? null : BigDecimal.valueOf(vehicle.maxPallets())));
                floor.add(percent(load.floorAreaM2(), CapacityLimits.floorOf(vehicle)));
                height.add(percent(load.maxStackHeightM(), vehicle.heightM()));
            }
        }

        return new PlanningKpis(trips.size(), distinctVehicles.size(), plannedOrders, unplannedCount, lateOrders,
                totalKm.setScale(3, RoundingMode.HALF_UP), totalMinutes,
                PlanningKpis.averagePercent(weight), PlanningKpis.averagePercent(volume),
                PlanningKpis.averagePercent(pallets), input.travel().anyEstimated(), null,
                ProposalPricing.NOT_ASKED, PlanningKpis.averagePercent(floor), PlanningKpis.averagePercent(height));
    }

    /** The stops the trip visits: its advisory stop list when given, else its orders' destinations. */
    private static List<UUID> stopsOf(ProposedTrip trip, Map<UUID, PlannableOrder> orders) {
        if (!trip.stopLocationIds().isEmpty()) {
            return trip.stopLocationIds();
        }
        List<UUID> stops = new ArrayList<>();
        for (UUID orderId : trip.orderIds()) {
            PlannableOrder order = orders.get(orderId);
            if (order != null && !stops.contains(order.destinationId())) {
                stops.add(order.destinationId());
            }
        }
        return stops;
    }

    /** One open run from the origin: kilometres, driving plus service minutes, arrival per stop. */
    static Run drive(PlanningInput input, List<UUID> stops) {
        return drive(input, input.originId(), stops);
    }

    /** The same run from {@code origin} - a vehicle's own depot when the day has more than one. */
    static Run drive(PlanningInput input, UUID origin, List<UUID> stops) {
        UUID at = origin;
        BigDecimal km = BigDecimal.ZERO;
        long minutes = 0;
        Map<UUID, Long> arrivals = new LinkedHashMap<>();
        for (UUID stop : stops) {
            km = km.add(input.travel().distanceKm(at, stop));
            minutes += input.travel().travelMinutes(at, stop);
            arrivals.putIfAbsent(stop, minutes);
            minutes += input.serviceMinutesAt(stop);
            at = stop;
        }
        return new Run(km, minutes, arrivals);
    }

    record Run(BigDecimal km, long minutes, Map<UUID, Long> arrivalByStop) {
    }

    private static BigDecimal percent(BigDecimal used, BigDecimal limit) {
        if (limit == null || limit.signum() <= 0) {
            return null;
        }
        return used.multiply(BigDecimal.valueOf(100)).divide(limit, 1, RoundingMode.HALF_UP);
    }
}
