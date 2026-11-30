package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.AssignmentStatus;
import com.ebim.tms.planning.domain.DeliveryResult;
import com.ebim.tms.planning.domain.StopSchedule;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripOrderAssignment;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.planning.domain.TripStop;
import com.ebim.tms.planning.infrastructure.TripOrderAssignmentRepository;
import com.ebim.tms.shared.notification.CustomerDisclosure;
import com.ebim.tms.shared.notification.CustomerNotice;
import com.ebim.tms.shared.notification.CustomerNoticeType;
import com.ebim.tms.shared.notification.CustomerNotificationPublisher;
import com.ebim.tms.shared.reference.OrderPlanningPort;
import com.ebim.tms.shared.reference.PlannableOrder;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The facts of a trip that may tell a final customer something (V80, ADR-032 decision 3), composed in one
 * place - the customer-facing twin of {@link TripAlertPublisher}, which calls it for the facts both
 * audiences hear (dispatch, delivery result) and next to which the stop services call it for the rest.
 *
 * <p>It turns a planning fact into one {@link CustomerNotice} per order it concerns: which orders are on
 * the trip or the stop, when the customer may expect them (ADR-011's estimate widened to a window, else
 * the stop's service window, never an invented time), and who carries them. Whether anybody is told is
 * the notification module's decision, behind {@link CustomerNotificationPublisher}.
 *
 * <p><b>Never fails the business change.</b> Everything here is wrapped: a by-product that cannot be
 * composed is logged and dropped. The reads are plain {@code SELECT}s of rows the caller's session can
 * see, and the write happens behind the port, inside a savepoint.
 */
@Component
public class CustomerNoticeTrigger {

    private static final Logger log = LoggerFactory.getLogger(CustomerNoticeTrigger.class);

    /** How old a delivery result may be and still be news to the customer. */
    static final java.time.Duration STALE_RESULT = java.time.Duration.ofHours(24);

    private final CustomerNotificationPublisher publisher;
    private final TripOrderAssignmentRepository assignments;
    private final OrderPlanningPort orders;

    public CustomerNoticeTrigger(CustomerNotificationPublisher publisher, TripOrderAssignmentRepository assignments,
            OrderPlanningPort orders) {
        this.publisher = publisher;
        this.assignments = assignments;
        this.orders = orders;
    }

    /** «Tu pedido salió»: every order on the trip, each with its own stop's window. */
    public void dispatched(CompanyScope scope, Trip trip, OffsetDateTime dispatchedAt) {
        guarded(scope, "dispatch", () -> {
            List<CustomerNotice> notices = new ArrayList<>();
            ordersByStop(scope, trip).forEach((stop, orderIds) -> orderIds.forEach(orderId ->
                    notices.add(notice(scope, CustomerNoticeType.TRIP_DISPATCHED, trip, stop, orderId, dispatchedAt,
                            null))));
            return notices;
        });
    }

    /** «El conductor llegó»: the orders of the stop the vehicle reported at. */
    public void stopArrived(CompanyScope scope, Trip trip, TripStop stop, OffsetDateTime arrivedAt) {
        guarded(scope, "arrival", () -> ordersAt(scope, trip, stop).stream()
                .map(orderId -> notice(scope, CustomerNoticeType.DRIVER_ARRIVED, trip, stop, orderId, arrivedAt,
                        stop.id().toString()))
                .toList());
    }

    /**
     * «El conductor está cerca»: a stop was resolved, so the next outstanding one - by the planner's
     * sequence - is where the vehicle goes now. Its customers are told they are next.
     */
    public void stopResolved(CompanyScope scope, Trip trip, TripStop resolved, OffsetDateTime resolvedAt) {
        guarded(scope, "next stop", () -> {
            if (trip.status() != TripStatus.IN_TRANSIT) {
                return List.of();
            }
            Optional<TripStop> next = trip.stops().stream()
                    .filter(stop -> stop.sequence() > resolved.sequence())
                    .filter(stop -> !stop.executionStatus().isResolved())
                    .min(Comparator.comparingInt(TripStop::sequence));
            if (next.isEmpty()) {
                return List.of();
            }
            TripStop stop = next.get();
            return ordersAt(scope, trip, stop).stream()
                    .map(orderId -> notice(scope, CustomerNoticeType.DRIVER_NEARBY, trip, stop, orderId, resolvedAt,
                            stop.id().toString()))
                    .toList();
        });
    }

    /**
     * The outcome of one order: delivered, partly, or not. {@code NOT_ATTEMPTED} is a failure from the
     * customer's side - the goods did not arrive.
     */
    public void deliveryRecorded(CompanyScope scope, Trip trip, TripStop stop, UUID orderId, DeliveryResult result,
            OffsetDateTime recordedAt) {
        guarded(scope, "delivery", () -> {
            // A result keyed in days later - the signed note came back - is a record, not news: the
            // customer is not messaged about yesterday's delivery today.
            if (recordedAt.isBefore(OffsetDateTime.now().minus(STALE_RESULT))) {
                return List.of();
            }
            CustomerNoticeType type = switch (result) {
                case DELIVERED -> CustomerNoticeType.DELIVERED;
                case PARTIAL -> CustomerNoticeType.PARTIALLY_DELIVERED;
                case REJECTED, FAILED, NOT_ATTEMPTED -> CustomerNoticeType.DELIVERY_FAILED;
            };
            return List.of(notice(scope, type, trip, stop, orderId, recordedAt, null));
        });
    }

    /**
     * The estimates of a trip on the road were recomputed (ADR-011). Every stop not reached yet carries its
     * new estimate; the notification module decides whether it moved enough since the customer was last
     * told. Keyed on the estimate itself, so recomputing to the same minute queues nothing new.
     */
    public void etaRecomputed(CompanyScope scope, Trip trip, List<StopSchedule> schedule, OffsetDateTime at) {
        guarded(scope, "ETA", () -> {
            if (trip.status() != TripStatus.IN_TRANSIT) {
                return List.of();
            }
            Map<Integer, StopSchedule> bySequence = schedule.stream()
                    .collect(Collectors.toMap(StopSchedule::sequence, Function.identity(), (a, b) -> a));
            Map<TripStop, List<UUID>> byStop = ordersByStop(scope, trip);
            List<CustomerNotice> notices = new ArrayList<>();
            byStop.forEach((stop, orderIds) -> {
                StopSchedule planned = bySequence.get(stop.sequence());
                if (planned == null || !planned.isScheduled() || stop.actualArrivalAt() != null
                        || stop.executionStatus().isResolved()) {
                    return;
                }
                String distinction = Long.toString(planned.arrivalAt().toEpochSecond() / 60);
                orderIds.forEach(orderId -> notices.add(notice(scope, CustomerNoticeType.ETA_UPDATED, trip, stop,
                        orderId, at, distinction, planned.arrivalAt())));
            });
            return notices;
        });
    }

    private CustomerNotice notice(CompanyScope scope, CustomerNoticeType type, Trip trip, TripStop stop, UUID orderId,
            OffsetDateTime at, String distinction) {
        return notice(scope, type, trip, stop, orderId, at, distinction, stop == null ? null : stop.etaArrivalAt());
    }

    private CustomerNotice notice(CompanyScope scope, CustomerNoticeType type, Trip trip, TripStop stop, UUID orderId,
            OffsetDateTime at, String distinction, OffsetDateTime estimate) {
        CustomerDisclosure.Window window = stop == null ? null
                : CustomerDisclosure.arrivalWindow(estimate, trip.planningDate(), stop.serviceWindowStart(),
                        stop.serviceWindowEnd(), scope.zoneId());
        return new CustomerNotice(type, orderId, trip.id(), stop == null ? null : stop.id(), at, estimate,
                window == null ? null : window.from(), window == null ? null : window.to(), trip.carrierId(),
                trip.vehicleId(), distinction);
    }

    /** The trip's orders, by the stop that serves their destination. */
    private Map<TripStop, List<UUID>> ordersByStop(CompanyScope scope, Trip trip) {
        List<UUID> orderIds = assignments.findByTripIdAndStatusOrderByAssignedAtAsc(trip.id(), AssignmentStatus.ACTIVE)
                .stream()
                .filter(assignment -> scope.companyId().equals(assignment.companyId()))
                .map(TripOrderAssignment::orderId)
                .distinct()
                .toList();
        if (orderIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, PlannableOrder> found = orders.findAllInCompany(Set.copyOf(orderIds), scope.companyId());
        Map<UUID, TripStop> stopByDestination = trip.stops().stream()
                .collect(Collectors.toMap(TripStop::destinationId, Function.identity(), (a, b) -> a));
        Map<TripStop, List<UUID>> byStop = new java.util.LinkedHashMap<>();
        for (UUID orderId : orderIds) {
            PlannableOrder order = found.get(orderId);
            TripStop stop = order == null ? null : stopByDestination.get(order.destinationId());
            if (stop != null) {
                byStop.computeIfAbsent(stop, key -> new ArrayList<>()).add(orderId);
            }
        }
        return byStop;
    }

    private List<UUID> ordersAt(CompanyScope scope, Trip trip, TripStop stop) {
        return ordersByStop(scope, trip).entrySet().stream()
                .filter(entry -> Objects.equals(entry.getKey().id(), stop.id()))
                .flatMap(entry -> entry.getValue().stream())
                .toList();
    }

    private void guarded(CompanyScope scope, String what, java.util.function.Supplier<List<CustomerNotice>> compose) {
        try {
            List<CustomerNotice> notices = compose.get();
            if (!notices.isEmpty()) {
                publisher.publish(scope, notices);
            }
        } catch (RuntimeException failure) {
            log.warn("Customer notices for a {} on company {} could not be composed; the business change stands",
                    what, scope.companyId(), failure);
        }
    }
}
