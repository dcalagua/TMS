package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.AssignmentStatus;
import com.ebim.tms.planning.domain.ShipmentEventType;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripOrderAssignment;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.planning.domain.TripStop;
import com.ebim.tms.planning.infrastructure.ExternalDispatchRepository;
import com.ebim.tms.planning.infrastructure.TripOrderAssignmentRepository;
import com.ebim.tms.planning.infrastructure.TripRepository;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.reference.OrderPlanningPort;
import com.ebim.tms.shared.reference.OrderTripReleasePort;
import com.ebim.tms.shared.reference.PlannableOrder;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Planning's half of «Reprogramar» (V95, ADR-043): an order comes off the trips that have not left.
 *
 * <p>Before V95 an order left a trip only while the trip was a draft ({@code TripService.removeOrder});
 * a confirmed plan could only be cancelled whole (ADR-013 section 9). This is the one other way out, and
 * it is narrow on purpose:
 * <ul>
 *   <li>the trip is {@code DRAFT}, {@code CONFIRMED} or {@code READY_FOR_DISPATCH}, and no warehouse
 *       dispatch was received for it - once the goods have left, or a warehouse says they have, the
 *       answer is a delivery result, not a new date;</li>
 *   <li>the order is not the last one on a committed trip - an empty confirmed shipment is not a plan,
 *       and cancelling it is the existing, announced way out;</li>
 *   <li>the trip's version is bumped (as every assignment change does), its stop for the order's
 *       destination goes when nothing else is delivered there, the remaining stops keep their order,
 *       and the estimates from that point on are cleared - a stale arrival time looks current;</li>
 *   <li>a plan the warehouse was told about hears {@code SHIPMENT_CHANGED} ({@code change=ORDER_REMOVED}),
 *       the same event an urgent insertion publishes for {@code ORDER_ADDED} (ADR-037).</li>
 * </ul>
 */
@Service
public class OrderTripReleaseService implements OrderTripReleasePort {

    private static final Set<TripStatus> UNDISPATCHED =
            EnumSet.of(TripStatus.DRAFT, TripStatus.CONFIRMED, TripStatus.READY_FOR_DISPATCH);

    private final TripRepository tripRepository;
    private final TripOrderAssignmentRepository assignmentRepository;
    private final TripAssignmentService assignments;
    private final ExternalDispatchRepository externalDispatches;
    private final ShipmentEventPublisher events;
    private final OrderPlanningPort orderPlanningPort;
    private final AuditActorProvider auditActorProvider;
    private final AuditRecorder auditRecorder;

    @SuppressWarnings("java:S107")
    public OrderTripReleaseService(TripRepository tripRepository, TripOrderAssignmentRepository assignmentRepository,
            TripAssignmentService assignments, ExternalDispatchRepository externalDispatches,
            ShipmentEventPublisher events, OrderPlanningPort orderPlanningPort,
            AuditActorProvider auditActorProvider, AuditRecorder auditRecorder) {
        this.tripRepository = tripRepository;
        this.assignmentRepository = assignmentRepository;
        this.assignments = assignments;
        this.externalDispatches = externalDispatches;
        this.events = events;
        this.orderPlanningPort = orderPlanningPort;
        this.auditActorProvider = auditActorProvider;
        this.auditRecorder = auditRecorder;
    }

    @Override
    @Transactional
    public TripRelease releaseFromUndispatchedTrips(CompanyScope scope, UUID orderId, String reason) {
        UUID companyId = scope.companyId();
        // Trip id order, the lock order of every move (TripService.moveOrder), so two reschedules of a
        // split order and a planner cannot deadlock.
        Map<UUID, TripOrderAssignment> activeByTrip = new TreeMap<>();
        for (TripOrderAssignment assignment : assignmentRepository.findByOrderIdOrderByAssignedAtDesc(orderId)) {
            if (assignment.companyId().equals(companyId) && assignment.status() == AssignmentStatus.ACTIVE) {
                activeByTrip.put(assignment.tripId(), assignment);
            }
        }
        if (activeByTrip.isEmpty()) {
            return TripRelease.NONE;
        }

        // First pass, unlocked and without loading a trip: refuse what can be refused before anything is
        // locked or changed.
        String orderNumber = orderNumber(scope, orderId);
        List<UUID> releasable = new ArrayList<>();
        for (UUID tripId : activeByTrip.keySet()) {
            TripRepository.TripStatusRow row = tripRepository.findStatusRow(tripId, companyId)
                    .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));
            if (row.getStatus() == TripStatus.COMPLETED) {
                continue;
            }
            requireUndispatched(companyId, tripId, row.getStatus(), row.getShipmentNumber(), orderNumber);
            releasable.add(tripId);
        }
        if (releasable.isEmpty()) {
            return TripRelease.NONE;
        }
        if (!scope.has(Permission.PLANNING_TRIP_MANAGE)) {
            throw new AccessDeniedException("Taking an order off its trip needs "
                    + Permission.PLANNING_TRIP_MANAGE.code() + ".");
        }

        UUID actorId = auditActorProvider.requireAppUserId();
        String removalReason = reason == null || reason.isBlank() ? "Rescheduled" : reason;
        List<ReleasedTrip> released = new ArrayList<>();
        for (UUID tripId : releasable) {
            // Locked and version-bumped, then judged again: the trip may have moved since the first pass.
            Trip trip = tripRepository.findByIdAndCompanyIdForAssignment(tripId, companyId)
                    .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));
            requireUndispatched(companyId, tripId, trip.status(), trip.shipmentNumber(), orderNumber);
            TripOrderAssignment assignment = assignmentRepository
                    .findByTripIdAndOrderIdAndStatus(tripId, orderId, AssignmentStatus.ACTIVE)
                    .orElseThrow(() -> new ConflictException("Order " + orderNumber + " was taken off trip "
                            + trip.shipmentNumber() + " by someone else. Reload and try again."));
            boolean committed = trip.status() != TripStatus.DRAFT;
            if (committed && assignments.activeAssignments(tripId).size() == 1) {
                throw new ConflictException("Order " + orderNumber + " is the only order on confirmed trip "
                        + trip.shipmentNumber() + ". Cancel the trip instead - that returns the order to the pool"
                        + " and tells the warehouse - and then reschedule it.");
            }

            Integer removedAt = stopSequenceOf(trip, orderId, companyId);
            Set<UUID> destinationsBefore = destinationsOf(trip);
            assignments.closeAndRelease(assignment, removalReason, actorId);
            assignments.refreshStops(trip, companyId, actorId);
            if (removedAt != null && !destinationsOf(trip).equals(destinationsBefore)) {
                // The legs from the removed stop onwards changed: their estimates are stale. A blank is
                // honest; the planner recomputes («Recalcular ETA») when it matters.
                for (TripStop stop : trip.stops()) {
                    if (stop.sequence() >= removedAt) {
                        stop.clearSchedule();
                    }
                }
            }
            trip.touch(actorId);
            Trip saved = save(trip);

            boolean announced = saved.confirmedAt() != null;
            if (announced) {
                Map<String, Object> change = new LinkedHashMap<>();
                change.put("change", "ORDER_REMOVED");
                change.put("orderNumber", orderNumber);
                change.put("reason", removalReason);
                events.publish(scope, saved, ShipmentEventType.SHIPMENT_CHANGED, OffsetDateTime.now(), change);
            }
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("orderId", orderId.toString());
            detail.put("orderNumber", orderNumber);
            detail.put("tripStatus", saved.status().name());
            detail.put("reason", removalReason);
            detail.put("rescheduled", true);
            auditRecorder.record(scope, AuditAggregateType.TRIP, saved.id(), AuditAction.REMOVE_ORDER, detail);
            released.add(new ReleasedTrip(saved.id(), saved.shipmentNumber(), saved.status().name(), announced));
        }
        return new TripRelease(released);
    }

    private void requireUndispatched(UUID companyId, UUID tripId, TripStatus status, String shipmentNumber,
            String orderNumber) {
        if (!UNDISPATCHED.contains(status)) {
            throw new ConflictException("Order " + orderNumber + " is on trip " + shipmentNumber + ", which is "
                    + status + ": it is already on the road, so record the delivery result instead of"
                    + " rescheduling it.");
        }
        if (!externalDispatches.findByCompanyIdAndTripIdOrderByReceivedAtDesc(companyId, tripId).isEmpty()) {
            throw new ConflictException("The warehouse has already confirmed the dispatch of trip "
                    + shipmentNumber + " carrying order " + orderNumber + ": it is already on the road,"
                    + " so record the delivery result instead of rescheduling it.");
        }
    }

    /** The sequence of the stop that delivers this order, or null when the trip has none for it. */
    private Integer stopSequenceOf(Trip trip, UUID orderId, UUID companyId) {
        PlannableOrder order = orderPlanningPort.findAllInCompany(Set.of(orderId), companyId).get(orderId);
        if (order == null) {
            return null;
        }
        return trip.stops().stream()
                .filter(stop -> stop.destinationId().equals(order.destinationId()))
                .map(TripStop::sequence)
                .findFirst()
                .orElse(null);
    }

    private static Set<UUID> destinationsOf(Trip trip) {
        return Set.copyOf(trip.stops().stream().map(TripStop::destinationId).toList());
    }

    private String orderNumber(CompanyScope scope, UUID orderId) {
        PlannableOrder order = orderPlanningPort.findAllInCompany(Set.of(orderId), scope.companyId()).get(orderId);
        return order == null ? orderId.toString() : order.orderNumber();
    }

    private Trip save(Trip trip) {
        try {
            return tripRepository.saveAndFlush(trip);
        } catch (ObjectOptimisticLockingFailureException raced) {
            throw new ConflictException("This trip was changed by someone else since it was loaded. Reload and try again.");
        }
    }
}
