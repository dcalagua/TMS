package com.ebim.tms.orders.application;

import com.ebim.tms.orders.application.port.OrderRescheduleStorePort;
import com.ebim.tms.orders.application.port.TransportOrderStorePort;
import com.ebim.tms.orders.domain.OrderReschedule;
import com.ebim.tms.orders.domain.OrderStatus;
import com.ebim.tms.orders.domain.RescheduleReason;
import com.ebim.tms.orders.domain.TransportOrder;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.OrderTripReleasePort;
import com.ebim.tms.shared.reference.OrderTripReleasePort.TripRelease;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * «Reprogramar» (migration V95, ADR-043): an order gets a new service date and a reason, and comes off the
 * trip it was on if that trip has not left - all in one transaction.
 *
 * <h2>The rules</h2>
 * <ul>
 *   <li>The order is {@code NOT_READY}, {@code READY_FOR_PLANNING} or {@code PLANNED}. In execution it is
 *       on the road (record the delivery result); closed out it is reopened or redelivered; cancelled it is
 *       over.</li>
 *   <li>The new date is today or later in the company's zone, and differs from the current one.</li>
 *   <li>A share on a trip that has not left - {@code DRAFT}, {@code CONFIRMED}, {@code READY_FOR_DISPATCH},
 *       no warehouse dispatch - comes off it through {@link OrderTripReleasePort}, planning's use case: the
 *       trip is locked and its version bumped, the stop goes when it is empty, a confirmed plan announces
 *       {@code SHIPMENT_CHANGED}. A share that has left refuses the whole reschedule.</li>
 *   <li><b>Not a content edit.</b> The order keeps {@code NOT_READY} or {@code READY_FOR_PLANNING} (a
 *       {@code PLANNED} one returns to {@code READY_FOR_PLANNING}); it is not reset to {@code NOT_READY}
 *       the way an edit is, because nothing a release judged about it has changed but the day. A run
 *       takes orders whose service date is its date, which is what makes the new date effective.</li>
 *   <li>Every reschedule is a row of {@code tms.order_reschedule} and an {@code ORDER_RESCHEDULED} audit
 *       event; «Reprogramado (n)» is counted from the rows.</li>
 * </ul>
 */
@Service
public class OrderRescheduleService {

    private final TransportOrderStorePort transportOrderStore;
    private final OrderRescheduleStorePort rescheduleStore;
    private final OrderTripReleasePort tripReleasePort;
    private final OrderService orderService;
    private final AuditActorProvider auditActorProvider;
    private final AuditRecorder auditRecorder;

    public OrderRescheduleService(TransportOrderStorePort transportOrderStore,
            OrderRescheduleStorePort rescheduleStore, OrderTripReleasePort tripReleasePort,
            OrderService orderService, AuditActorProvider auditActorProvider, AuditRecorder auditRecorder) {
        this.transportOrderStore = transportOrderStore;
        this.rescheduleStore = rescheduleStore;
        this.tripReleasePort = tripReleasePort;
        this.orderService = orderService;
        this.auditActorProvider = auditActorProvider;
        this.auditRecorder = auditRecorder;
    }

    /** One row of the history, newest first in {@link #history}. */
    @DeclaredNullability
    public record OrderRescheduleView(UUID id, LocalDate fromServiceDate, LocalDate toServiceDate,
            RescheduleReason reasonCode, @Nullable String note, @Nullable UUID releasedTripId,
            @Nullable String releasedShipmentNumber, OffsetDateTime createdAt, @Nullable UUID createdBy) {

        static OrderRescheduleView from(OrderReschedule row) {
            return new OrderRescheduleView(row.id(), row.fromServiceDate(), row.toServiceDate(),
                    row.reasonCode(), row.note(), row.releasedTripId(), row.releasedShipmentNumber(),
                    row.createdAt(), row.createdBy());
        }
    }

    /** What one reschedule did, for the bulk result. */
    public record Outcome(TransportOrder order, LocalDate fromServiceDate, TripRelease release) {
    }

    @Transactional
    public OrderDetailView reschedule(CompanyScope scope, UUID orderId, RescheduleRequests.RescheduleRequest request) {
        return orderService.detailOf(scope, apply(scope, orderId, request).order());
    }

    /**
     * The single-order rule, in its own transaction - what the bulk endpoint calls once per order, so a
     * refusal rolls back only its own order (and the trip it would have come off).
     */
    @Transactional
    public Outcome rescheduleOne(CompanyScope scope, UUID orderId, RescheduleRequests.RescheduleRequest request) {
        return apply(scope, orderId, request);
    }

    @Transactional(readOnly = true)
    public List<OrderRescheduleView> history(CompanyScope scope, UUID orderId) {
        transportOrderStore.findByIdAndCompanyId(orderId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        return rescheduleStore.findByOrderIdAndCompanyIdOrderByCreatedAtDesc(orderId, scope.companyId())
                .stream().map(OrderRescheduleView::from).toList();
    }

    private Outcome apply(CompanyScope scope, UUID orderId, RescheduleRequests.RescheduleRequest request) {
        RescheduleRequests.Reason reason = RescheduleRequests.reason(request.reasonCode(), request.note());
        RescheduleRequests.requireNotPast(request.serviceDate(), scope.today());
        TransportOrder order = transportOrderStore.findByIdAndCompanyId(orderId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        requireReschedulable(order, request.serviceDate());

        // Planning first: it locks the trips, then (through the allocation) the order - the lock order of
        // every assignment. Refuses, and changes nothing, when a share has left.
        TripRelease release = tripReleasePort.releaseFromUndispatchedTrips(scope, orderId,
                "Rescheduled to " + request.serviceDate() + " (" + reason.code() + ")");

        transportOrderStore.lockAndRefresh(Set.of(orderId), scope.companyId());
        requireReschedulable(order, request.serviceDate());
        if (!order.allocated().isZero()) {
            throw new ConflictException("Part of order " + order.orderNumber() + " has already left on a trip: it is"
                    + " on the road, so record the delivery result instead of rescheduling it.");
        }

        UUID actorId = auditActorProvider.requireAppUserId();
        LocalDate from = order.serviceDate();
        order.reschedule(request.serviceDate(), actorId);
        TransportOrder saved = save(order);
        rescheduleStore.saveAndFlush(new OrderReschedule(scope.companyId(), orderId, from, request.serviceDate(),
                reason.code(), reason.note(), release.firstTripId(), release.shipmentNumbers(), actorId, null));

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("orderNumber", saved.orderNumber());
        detail.put("fromServiceDate", from.toString());
        detail.put("toServiceDate", request.serviceDate().toString());
        detail.put("reasonCode", reason.code().name());
        if (reason.note() != null) {
            detail.put("note", reason.note());
        }
        if (!release.isEmpty()) {
            detail.put("releasedFromShipment", release.shipmentNumbers());
        }
        auditRecorder.record(scope, AuditAggregateType.TRANSPORT_ORDER, saved.id(), AuditAction.ORDER_RESCHEDULED,
                detail);
        return new Outcome(saved, from, release);
    }

    private static void requireReschedulable(TransportOrder order, LocalDate newDate) {
        OrderStatus status = order.status();
        switch (status) {
            case NOT_READY, READY_FOR_PLANNING, PLANNED -> {
                // reschedulable
            }
            case IN_EXECUTION -> throw new ConflictException("Order " + order.orderNumber() + " is already on the road:"
                    + " record the delivery result instead of rescheduling it.");
            case PARTIALLY_DELIVERED, DELIVERY_FAILED -> throw new ConflictException("Order " + order.orderNumber()
                    + " came back short: plan a second attempt with «Reabrir» or «Reeditar» instead of rescheduling"
                    + " it.");
            case DELIVERED -> throw new ConflictException("Order " + order.orderNumber()
                    + " has been delivered: there is nothing to reschedule.");
            case CANCELLED -> throw new ConflictException("Order " + order.orderNumber()
                    + " is cancelled: there is nothing to reschedule.");
        }
        if (newDate.equals(order.serviceDate())) {
            throw new ConflictException("Order " + order.orderNumber() + " is already scheduled for " + newDate
                    + ": choose a different date.");
        }
    }

    private TransportOrder save(TransportOrder order) {
        try {
            return transportOrderStore.saveAndFlush(order);
        } catch (ObjectOptimisticLockingFailureException raced) {
            throw new ConflictException("This order was changed by someone else since it was loaded. Reload and try again.");
        } catch (DataIntegrityViolationException raced) {
            throw new ConflictException("This order could not be saved due to a conflicting value.");
        }
    }
}
