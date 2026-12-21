package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.PlanningProposal.ProposedTrip;
import com.ebim.tms.planning.application.PlanningProposal.UnplannedOrder;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.PlannableOrder;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What automatic planning did, or would do.
 *
 * <p>One shape for both {@code preview} and {@code apply} on purpose: a preview a planner trusts
 * is one that looks exactly like the result, differing in a single boolean. Two shapes would
 * invite the two paths to drift, and the drift would be invisible until a plan did something the
 * preview had not shown.
 *
 * <p>Codes and numbers are resolved here rather than left as ids. A proposal is something a human
 * reads before deciding, and "vehicle 8f1c-..." is not something anyone decides from.
 *
 * @param applied     false for a preview, true when the draft trips were actually created
 * @param engine      which algorithm produced this ({@link PlanningEngine#name()})
 * @param proposed    every proposed load, whether or not it was written
 * @param created     the trips that now exist; empty on a preview
 * @param unplanned   every order left over, with a reason
 * @param ordersConsidered how many eligible orders the snapshot held - the denominator a planner
 *                    needs to judge the rest of this record
 * @param vehiclesOffered how many vehicles were free for this date
 */
@DeclaredNullability
public record AutoPlanView(
        boolean applied,
        String engine,
        List<ProposedTripView> proposed,
        List<TripDetailView> created,
        List<UnplannedOrderView> unplanned,
        int ordersConsidered,
        int vehiclesOffered,
        /**
         * What this proposal costs a day (JOB 05). Never null - an engine that scores nothing
         * reports {@link PlanningKpis#NONE}. It is what makes previewing the same run under two
         * engines a comparison rather than two opinions.
         */
        PlanningKpis kpis,
        /**
         * Where every proposed trip starts, for the proposal's map. Null when the origin has no
         * coordinates - the screen then draws the stops alone.
         */
        @Nullable PlaceView origin) {

    /**
     * One proposed load, in the words of the screen rather than of the engine.
     *
     * @param stops the stops in the order the engine would visit them, each with its coordinates
     *              (null when the location has none) and the orders it receives - what the planner
     *              needs to see the proposal on a map before applying it
     */
    @DeclaredNullability
    public record ProposedTripView(
            UUID vehicleId, @Nullable String vehicleCode, @Nullable UUID routeId, List<String> orderNumbers,
            int stopCount, List<ProposedStopView> stops) {
    }

    /** A stop of a proposed trip. Coordinates are null when the location has none. */
    @DeclaredNullability
    public record ProposedStopView(UUID locationId, @Nullable String name, @Nullable BigDecimal latitude,
            @Nullable BigDecimal longitude, List<String> orderNumbers) {
    }

    /** A named place with its coordinates. */
    @DeclaredNullability
    public record PlaceView(UUID locationId, @Nullable String name, BigDecimal latitude, BigDecimal longitude) {
    }

    /**
     * The display names and places a view resolves ids against. {@code places} holds the run's
     * origin and every destination, as the snapshot already resolved them - nothing is looked up
     * twice.
     */
    record Display(Map<UUID, String> orderNumbers, Map<UUID, String> vehicleCodes,
            Map<UUID, MasterReference> places, UUID originId, List<PlannableOrder> orders) {
    }

    /** One order that will not be planned, and why - {@code reason} is the enum name, translated by the UI. */
    @DeclaredNullability
    public record UnplannedOrderView(UUID orderId, @Nullable String orderNumber,
            PlanningProposal.UnplannedReason reason) {
    }

    static AutoPlanView preview(PlanningProposal proposal, Display display) {
        return new AutoPlanView(false, proposal.engine(), proposedViews(proposal, display),
                List.of(), unplannedViews(proposal), display.orderNumbers().size(), display.vehicleCodes().size(),
                proposal.kpis(), originOf(display));
    }

    static AutoPlanView applied(PlanningProposal proposal, List<TripDetailView> created, Display display) {
        return new AutoPlanView(true, proposal.engine(), proposedViews(proposal, display),
                List.copyOf(created), unplannedViews(proposal), display.orderNumbers().size(),
                display.vehicleCodes().size(), proposal.kpis(), originOf(display));
    }

    private static PlaceView originOf(Display display) {
        MasterReference origin = display.places().get(display.originId());
        if (origin == null || origin.latitude() == null || origin.longitude() == null) {
            return null;
        }
        return new PlaceView(origin.id(), origin.name(), origin.latitude(), origin.longitude());
    }

    private static List<ProposedTripView> proposedViews(PlanningProposal proposal, Display display) {
        Map<UUID, UUID> destinationOf = new LinkedHashMap<>();
        display.orders().forEach(order -> destinationOf.put(order.id(), order.destinationId()));
        return proposal.trips().stream()
                .map(trip -> new ProposedTripView(trip.vehicleId(), display.vehicleCodes().get(trip.vehicleId()),
                        trip.routeId(), orderNumbersOf(trip, display.orderNumbers()), trip.stopLocationIds().size(),
                        stopsOf(trip, display, destinationOf)))
                .toList();
    }

    private static List<ProposedStopView> stopsOf(ProposedTrip trip, Display display, Map<UUID, UUID> destinationOf) {
        List<ProposedStopView> stops = new ArrayList<>(trip.stopLocationIds().size());
        for (UUID locationId : trip.stopLocationIds()) {
            MasterReference place = display.places().get(locationId);
            List<String> numbers = trip.orderIds().stream()
                    .filter(orderId -> locationId.equals(destinationOf.get(orderId)))
                    .map(display.orderNumbers()::get)
                    .filter(java.util.Objects::nonNull)
                    .toList();
            stops.add(new ProposedStopView(locationId, place == null ? null : place.name(),
                    place == null ? null : place.latitude(), place == null ? null : place.longitude(), numbers));
        }
        return stops;
    }

    private static List<String> orderNumbersOf(ProposedTrip trip, Map<UUID, String> orderNumbers) {
        return trip.orderIds().stream().map(orderNumbers::get).filter(java.util.Objects::nonNull).toList();
    }

    private static List<UnplannedOrderView> unplannedViews(PlanningProposal proposal) {
        return proposal.unplanned().stream()
                .map(AutoPlanView::toView)
                .toList();
    }

    private static UnplannedOrderView toView(UnplannedOrder unplanned) {
        return new UnplannedOrderView(unplanned.orderId(), unplanned.orderNumber(), unplanned.reason());
    }
}
