package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.AssignmentStatus;
import com.ebim.tms.planning.domain.TripOrderAssignment;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where orders' assignments to trips are kept ({@code tms.trip_order_assignment}). Implemented in {@code
 * infrastructure} over the JPA repository; the method names are the repository's on purpose, so the query
 * each one runs is obvious from the call site.
 */
public interface TripOrderAssignmentStorePort {

    /** Assigned-order counts for a page of planning runs, in one query. */
    List<RunOrderCount> countByPlanningRunIds(Collection<UUID> runIds, AssignmentStatus status);

    /**
     * Whether the order has an ACTIVE whole-order row on a trip that has already finished. That row
     * is history of a delivery attempt, not a plan: a failed or short order that was reopened
     * (ADR-009) is planned again from nothing, and this is how planning tells the two apart. The
     * finished row still holds V11's unique slot, so the re-attempt is stored as a share
     * ({@code whole_order = false}); the V37 ledger, not the index, is what serialises planners
     * racing for it.
     */
    boolean existsWholeOnFinishedTrip(UUID orderId);

    /**
     * The open assignments of several trips in one query, company-scoped - what the hold check of
     * dispatch readiness and the Control Tower's hold advisory read (ADR-014 section 7).
     */
    List<TripOrderAssignment> findByCompanyIdAndTripIdInAndStatus(UUID companyId, Collection<UUID> tripIds,
            AssignmentStatus status);

    /**
     * The order's current open assignment, if any. The partial unique index
     * {@code uq_trip_order_assignment_open_whole_order} guarantees there is at most one while V1
     * only assigns whole orders, which is why this returns an {@link Optional} rather than a list.
     */
    Optional<TripOrderAssignment> findByOrderIdAndStatusAndWholeOrderTrue(UUID orderId,
            AssignmentStatus status);

    /** The full history of one order, newest first - the audit answer to "where has this been planned?". */
    List<TripOrderAssignment> findByOrderIdOrderByAssignedAtDesc(UUID orderId);

    Optional<TripOrderAssignment> findByTripIdAndOrderIdAndStatus(UUID tripId, UUID orderId,
            AssignmentStatus status);

    List<TripOrderAssignment> findByTripIdAndStatusOrderByAssignedAtAsc(UUID tripId, AssignmentStatus status);

    /**
     * Which of {@code orderIds} still have an open carrier other than {@code excludedTripId}: an
     * ACTIVE assignment on a trip that has not finished ({@code DRAFT} to {@code IN_TRANSIT}). A
     * split order closes out only with its last carrier (docs/domain/SPLIT_ORDER_EXECUTION.md, R2),
     * and this is how the carrier that is closing learns it is not the last. Company-scoped in the
     * query, like every other read here.
     */
    List<UUID> findOrdersWithOtherOpenCarrier(Collection<UUID> orderIds, UUID companyId, UUID excludedTripId,
            AssignmentStatus status, Collection<com.ebim.tms.planning.domain.TripStatus> openStatuses);

    /**
     * The current load of one trip, computed in the database. Returns a row with zeros when the
     * trip carries nothing (a plain {@code SUM} over an empty set returns nulls, which
     * {@code COALESCE} turns into the honest "zero used", not "unknown").
     */
    TripLoad loadByTripId(UUID tripId, AssignmentStatus status);

    /** The same aggregate for a whole board, in one grouped query instead of one query per trip. */
    List<TripLoadRow> loadByTripIds(Collection<UUID> tripIds, AssignmentStatus status);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    TripOrderAssignment saveAndFlush(TripOrderAssignment entity);

    // Spring Data projections: declared here so the application reads the rows without knowing the
    // repository; the repository returns them.

    interface TripLoad {
        BigDecimal getWeightKg();

        BigDecimal getVolumeM3();

        BigDecimal getPallets();

        /** Square metres of floor (V62); zero when nothing on the trip was measured. */
        BigDecimal getFloorAreaM2();

        /** The tallest stack on the trip (V62) - a MAX, never a sum; null when none was measured. */
        BigDecimal getMaxStackHeightM();

        long getOrderCount();
    }

    interface RunOrderCount {
        UUID getRunId();

        long getOrderCount();
    }

    interface TripLoadRow extends TripLoad {
        UUID getTripId();
    }
}
