package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.SequenceOptimizationView.Plan;
import com.ebim.tms.planning.application.optimization.RouteSequenceOptimizer;
import com.ebim.tms.planning.application.optimization.VrpProblem;
import com.ebim.tms.planning.application.optimization.VrpSolution;
import com.ebim.tms.planning.domain.StopExecutionStatus;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.ReportedPosition;
import com.ebim.tms.shared.reference.TravelEstimate;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The pure half of re-optimising a trip on the road (ADR-037): which stops are fixed, where the vehicle
 * starts from, and the best order of the rest. No repository, no clock, no Spring - the service gathers
 * the inputs and writes the answer.
 *
 * <h2>Fixed and pending</h2>
 *
 * <p>Only {@link StopExecutionStatus#PENDING} stops move. A stop the vehicle is at ({@code ARRIVED},
 * {@code IN_SERVICE}) or has resolved ({@code COMPLETED}, {@code SKIPPED}, {@code FAILED}) is history
 * or the present, and keeps its place at the front of the sequence in the order it already has.
 */
final class EnRoutePlanner {

    /** One stop as the planner needs it: where, in what order today, and how far along. */
    record StopState(UUID stopId, UUID destinationId, int sequence, StopExecutionStatus status,
            OffsetDateTime actualArrivalAt, OffsetDateTime actualDepartureAt) {

        boolean pending() {
            return status == StopExecutionStatus.PENDING;
        }

        boolean atStop() {
            return status == StopExecutionStatus.ARRIVED || status == StopExecutionStatus.IN_SERVICE;
        }
    }

    /** The answer: the fixed prefix, the pending stops as they are and as proposed, both measured. */
    record Proposal(List<StopState> fixed, List<UUID> currentPending, List<UUID> proposedPending, Plan current,
            Plan proposed, boolean improved, int unlocated) {
    }

    private EnRoutePlanner() {
    }

    /** The stops nobody may move, in their current order. */
    static List<StopState> fixed(List<StopState> stops) {
        return stops.stream().filter(stop -> !stop.pending())
                .sorted(Comparator.comparingInt(StopState::sequence)).toList();
    }

    /** The stops the office may still reorder, in their current order. */
    static List<UUID> pending(List<StopState> stops) {
        return stops.stream().filter(StopState::pending)
                .sorted(Comparator.comparingInt(StopState::sequence)).map(StopState::destinationId).toList();
    }

    /** The whole new sequence: the fixed prefix as it is, then the pending stops in {@code pendingOrder}. */
    static List<UUID> compose(List<StopState> stops, List<UUID> pendingOrder) {
        List<UUID> order = new ArrayList<>(stops.size());
        fixed(stops).forEach(stop -> order.add(stop.destinationId()));
        order.addAll(pendingOrder);
        return List.copyOf(order);
    }

    /**
     * Where the vehicle is now and when it can drive on.
     *
     * <ol>
     *   <li>Standing at a stop: from there, once its service is done (arrival + service time, never
     *       before {@code now}).</li>
     *   <li>A position younger than {@code maxPositionAge}: from there, now.</li>
     *   <li>The last stop it resolved: from there, now.</li>
     *   <li>The origin: from there, now - or the actual departure if that is later.</li>
     * </ol>
     */
    static VehicleStart startOf(List<StopState> stops, Map<UUID, MasterReference> places,
            Map<UUID, Integer> serviceMinutes, Optional<ReportedPosition> position, Duration maxPositionAge,
            MasterReference origin, OffsetDateTime departedAt, OffsetDateTime now) {
        Optional<StopState> here = stops.stream().filter(StopState::atStop)
                .max(Comparator.comparingInt(StopState::sequence));
        if (here.isPresent()) {
            StopState stop = here.get();
            MasterReference place = places.get(stop.destinationId());
            OffsetDateTime arrived = stop.actualArrivalAt() == null ? now : stop.actualArrivalAt();
            OffsetDateTime leaves = arrived.plusMinutes(serviceMinutes.getOrDefault(stop.destinationId(), 0));
            return start(VehicleStart.Source.AT_STOP, place, leaves.isBefore(now) ? now : leaves, null);
        }
        if (position.isPresent() && position.get().occurredAt() != null
                && !position.get().occurredAt().isBefore(now.minus(maxPositionAge))) {
            ReportedPosition reported = position.get();
            GeoPoint point = GeoPoint.of(reported.latitude(), reported.longitude());
            if (point != null) {
                return new VehicleStart(VehicleStart.Source.LIVE_POSITION, point, reported.latitude(),
                        reported.longitude(), null, now, reported.occurredAt(), true);
            }
        }
        Optional<StopState> last = stops.stream().filter(stop -> stop.status().isResolved())
                .filter(stop -> places.get(stop.destinationId()) != null
                        && places.get(stop.destinationId()).hasCoordinates())
                .max(Comparator.comparingInt(StopState::sequence));
        if (last.isPresent()) {
            return start(VehicleStart.Source.LAST_STOP, places.get(last.get().destinationId()), now, null);
        }
        OffsetDateTime from = departedAt != null && departedAt.isAfter(now) ? departedAt : now;
        return start(VehicleStart.Source.ORIGIN, origin, from, null);
    }

    static VehicleStart start(VehicleStart.Source source, MasterReference place, OffsetDateTime at,
            OffsetDateTime recordedAt) {
        BigDecimal latitude = place == null ? null : place.latitude();
        BigDecimal longitude = place == null ? null : place.longitude();
        return new VehicleStart(source, GeoPoint.of(latitude, longitude), latitude, longitude,
                place == null ? null : place.name(), at, recordedAt, false);
    }

    /**
     * The optimiser's best order for the pending stops, from the vehicle's start, against the current
     * one - never worse than what is there (ADR-034 section 4's rule, unchanged).
     */
    static Proposal propose(RouteFrame frame, List<StopState> stops, RouteSequenceOptimizer optimizer,
            VrpProblem.Settings settings) {
        List<StopState> fixed = fixed(stops);
        List<UUID> pending = pending(stops);
        int firstSequence = fixed.size() + 1;
        Plan current = frame.evaluate(pending, firstSequence);
        List<UUID> optimised = optimise(frame, pending, optimizer, settings);
        Plan candidate = frame.evaluate(optimised, firstSequence);
        boolean improved = isBetter(candidate, current);
        int unlocated = (int) pending.stream().filter(id -> frame.pointOf(id) == null).count();
        return new Proposal(fixed, pending, improved ? optimised : pending, current, improved ? candidate : current,
                improved, unlocated);
    }

    /** Fewer missed windows wins; then fewer kilometres; a tie keeps what the driver has. */
    static boolean isBetter(Plan candidate, Plan current) {
        if (candidate.windowViolations() != current.windowViolations()) {
            return candidate.windowViolations() < current.windowViolations();
        }
        return candidate.distanceKm().compareTo(current.distanceKm().subtract(new BigDecimal("0.001"))) < 0;
    }

    /**
     * Pending stops through the optimiser, the vehicle's start as the depot. A stop with no coordinates
     * keeps its relative order behind the located ones, never dropped.
     */
    static List<UUID> optimise(RouteFrame frame, List<UUID> pending, RouteSequenceOptimizer optimizer,
            VrpProblem.Settings settings) {
        List<UUID> located = pending.stream().filter(id -> frame.pointOf(id) != null).toList();
        List<UUID> unlocated = pending.stream().filter(id -> frame.pointOf(id) == null).toList();
        if (located.size() < 2 || frame.start().point() == null) {
            return pending;
        }

        int size = located.size() + 1;
        double[][] km = new double[size][size];
        double[][] minutes = new double[size][size];
        for (int from = 0; from < size; from++) {
            GeoPoint a = from == 0 ? frame.start().point() : frame.pointOf(located.get(from - 1));
            for (int to = 1; to < size; to++) {
                if (from == to) {
                    continue;
                }
                TravelEstimate leg = frame.leg(a, frame.pointOf(located.get(to - 1)));
                if (leg != null) {
                    km[from][to] = leg.distanceKm().doubleValue();
                    minutes[from][to] = leg.travelMinutes();
                }
            }
        }

        double departure = minuteOfDay(frame.start().at().atZoneSameInstant(frame.zone()).toLocalTime());
        VrpProblem.Vehicle vehicle = new VrpProblem.Vehicle("trip", new int[0], departure, Double.MAX_VALUE, Set.of());
        List<VrpProblem.Job> jobs = new ArrayList<>();
        for (int index = 0; index < located.size(); index++) {
            UUID destination = located.get(index);
            RouteFrame.Window window = frame.windowOf(destination);
            jobs.add(new VrpProblem.Job(destination.toString(), index + 1, new int[0],
                    frame.serviceMinutesOf(destination),
                    window.start() == null ? null : minuteOfDay(window.start()),
                    window.end() == null ? null : minuteOfDay(window.end()), Set.of()));
        }
        VrpSolution solution = optimizer.solve(new VrpProblem(0, km, minutes, List.of(vehicle), jobs, settings));

        LinkedHashSet<UUID> order = new LinkedHashSet<>();
        solution.routes().forEach(route -> route.jobIds().forEach(id -> order.add(UUID.fromString(id))));
        order.addAll(located);
        order.addAll(unlocated);
        return List.copyOf(order);
    }

    static double minuteOfDay(LocalTime time) {
        return time.toSecondOfDay() / 60.0;
    }
}
