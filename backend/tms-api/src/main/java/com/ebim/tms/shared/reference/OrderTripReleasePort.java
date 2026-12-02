package com.ebim.tms.shared.reference;

import com.ebim.tms.shared.security.CompanyScope;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * «Reprogramar» (V95, ADR-043) asks planning to take an order off the trips that have not left, so the
 * order can get a new service date. Called by {@code orders} and answered by {@code planning}, which
 * owns {@code tms.trip} and {@code tms.trip_order_assignment} - the direction {@link OrderFulfillmentPort}
 * already runs in, the other way round from {@link OrderPlanningPort}.
 *
 * <p>Runs inside the caller's transaction. Planning locks each trip (in id order) before the order, the
 * lock order every assignment already takes, so a reschedule and a planner on the same trip serialise.
 */
public interface OrderTripReleasePort {

    /**
     * Takes every active share of the order off its trips in {@code DRAFT}, {@code CONFIRMED} or
     * {@code READY_FOR_DISPATCH} that have no warehouse dispatch: closes the assignment, gives the
     * allocation back, removes the stop if nothing else is delivered there (the rest keep their order),
     * bumps the trip's version, clears the estimates the removal made stale and - when the plan had been
     * announced (the trip was confirmed) - publishes {@code SHIPMENT_CHANGED} with
     * {@code change=ORDER_REMOVED}.
     *
     * <p>Shares on trips that are already {@code COMPLETED} are history (a reopened order) or a departed
     * share the caller will see in the order's allocation; they are left alone.
     *
     * @param reason why, for the assignment's removal reason and the audit trail
     * @return the trips the order came off, empty when it was on none
     * @throws com.ebim.tms.shared.api.ConflictException when a share is on a trip that is on the road, or
     *     whose dispatch a warehouse already confirmed, or when the order is the last one on a committed
     *     trip (cancelling the trip is the way out); nothing has been changed
     * @throws org.springframework.security.access.AccessDeniedException when the order is on a trip and
     *     the caller may not change trips ({@code planning.trip:manage})
     */
    TripRelease releaseFromUndispatchedTrips(CompanyScope scope, UUID orderId, String reason);

    /** The trips an order came off. */
    record TripRelease(List<ReleasedTrip> trips) {

        public static final TripRelease NONE = new TripRelease(List.of());

        public TripRelease {
            trips = List.copyOf(trips);
        }

        public boolean isEmpty() {
            return trips.isEmpty();
        }

        /** The first trip, for the history's single trip column; null when none. */
        public UUID firstTripId() {
            return trips.isEmpty() ? null : trips.get(0).tripId();
        }

        /** Every shipment number, comma separated, for the history; null when none. */
        public String shipmentNumbers() {
            return trips.isEmpty() ? null
                    : trips.stream().map(ReleasedTrip::shipmentNumber).collect(Collectors.joining(", "));
        }
    }

    /**
     * One trip the order came off.
     *
     * @param tripStatus the trip's status, unchanged by the removal
     * @param announced whether {@code SHIPMENT_CHANGED} was published (the plan was confirmed)
     */
    record ReleasedTrip(UUID tripId, String shipmentNumber, String tripStatus, boolean announced) {
    }
}
