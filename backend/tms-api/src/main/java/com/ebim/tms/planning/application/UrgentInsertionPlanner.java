package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.SequenceOptimizationView.Plan;
import com.ebim.tms.planning.application.SequenceOptimizationView.Stop;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Cheapest feasible insertion of one urgent order into one trip, and the ranking of the trips that
 * could take it (ADR-037). Pure: a {@link RouteFrame} in, numbers out.
 *
 * <p>Every position the order may take is tried and the whole remaining route is re-scheduled each
 * time, so the figures include what the detour does to the stops after it - not only the two legs
 * either side. With tens of stops per trip that is a few hundred evaluations, which costs nothing
 * next to the routing lookups that fed them.
 */
final class UrgentInsertionPlanner {

    /**
     * Where the order goes and what it costs.
     *
     * @param position          1-based position in the trip's whole sequence after the insertion
     * @param joinsExistingStop the trip already stops at the order's destination: no detour, the order
     *                          is delivered there
     * @param newStop           the stop that serves the order in {@code after}
     */
    record Insertion(int position, boolean joinsExistingStop, Plan before, Plan after, BigDecimal addedKm,
            long addedMinutes, Stop newStop, int newViolations) {
    }

    private UrgentInsertionPlanner() {
    }

    /**
     * The best place for {@code destination} among {@code movable} - the stops that may still change
     * order (all of them before departure, the pending ones on the road), which follow {@code fixedCount}
     * stops that may not.
     *
     * <p>Best is: the fewest windows missed by the whole remaining route, then the fewest kilometres
     * added, then the fewest minutes. A position before a fixed stop is never offered.
     */
    static Insertion cheapest(RouteFrame frame, List<UUID> movable, int fixedCount, UUID destination) {
        int firstSequence = fixedCount + 1;
        Plan before = frame.evaluate(movable, firstSequence);
        int existing = movable.indexOf(destination);
        if (existing >= 0) {
            // The frame already carries the merged window of the stop (TripStopPlanner's envelope).
            Plan after = frame.evaluate(movable, firstSequence);
            return insertion(before, after, existing, firstSequence, true);
        }

        Insertion best = null;
        for (int index = 0; index <= movable.size(); index++) {
            List<UUID> candidate = new ArrayList<>(movable);
            candidate.add(index, destination);
            Plan after = frame.evaluate(candidate, firstSequence);
            Insertion option = insertion(before, after, index, firstSequence, false);
            if (best == null || BY_COST.compare(option, best) < 0) {
                best = option;
            }
        }
        return best;
    }

    /** The same figures for a position the planner chose rather than the cheapest one. */
    static Insertion at(RouteFrame frame, List<UUID> movable, int fixedCount, UUID destination, int position) {
        int firstSequence = fixedCount + 1;
        Plan before = frame.evaluate(movable, firstSequence);
        int existing = movable.indexOf(destination);
        if (existing >= 0) {
            return insertion(before, frame.evaluate(movable, firstSequence), existing, firstSequence, true);
        }
        int index = Math.max(0, Math.min(movable.size(), position - firstSequence));
        List<UUID> candidate = new ArrayList<>(movable);
        candidate.add(index, destination);
        return insertion(before, frame.evaluate(candidate, firstSequence), index, firstSequence, false);
    }

    private static Insertion insertion(Plan before, Plan after, int index, int firstSequence, boolean joins) {
        Stop newStop = after.stops().get(index);
        BigDecimal addedKm = after.distanceKm().subtract(before.distanceKm()).setScale(3, RoundingMode.HALF_UP);
        long addedMinutes = after.totalMinutes() - before.totalMinutes();
        return new Insertion(firstSequence + index, joins, before, after, addedKm, addedMinutes, newStop,
                after.windowViolations() - before.windowViolations());
    }

    private static final Comparator<Insertion> BY_COST = Comparator
            .comparingInt(Insertion::newViolations)
            .thenComparing(Insertion::addedKm)
            .thenComparingLong(Insertion::addedMinutes);

    /** One trip's answer, for the ranking. Null figures sort last: an unmeasured option is not a cheap one. */
    record Rankable(boolean feasible, int windowsNewlyAtRisk, BigDecimal addedKm, Long addedMinutes,
            BigDecimal capacityUsedPercentAfter, BigDecimal truckDistanceKm) {
    }

    /**
     * Feasible first; then fewest windows newly at risk; then fewest kilometres added; then fewest
     * minutes; then the most capacity left; then the truck closest right now.
     */
    static final Comparator<Rankable> RANKING = Comparator
            .comparing((Rankable r) -> !r.feasible())
            .thenComparingInt(Rankable::windowsNewlyAtRisk)
            .thenComparing(Rankable::addedKm, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Rankable::addedMinutes, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Rankable::capacityUsedPercentAfter, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Rankable::truckDistanceKm, Comparator.nullsLast(Comparator.naturalOrder()));
}
