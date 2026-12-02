package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.ShipmentEventType;
import com.ebim.tms.planning.domain.DispatchSource;
import com.ebim.tms.shared.api.DispatchRequiresExternalConfirmationException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.security.Permission;
import com.ebim.tms.shared.settings.CompanySettingsPort;
import com.ebim.tms.shared.settings.DispatchConfirmationMode;
import org.springframework.security.access.AccessDeniedException;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.planning.domain.TripStop;
import com.ebim.tms.planning.infrastructure.TripRepository;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import com.ebim.tms.shared.security.SystemJobAuthentication;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The execution half of the trip lifecycle: a confirmed plan becomes a shipment that is ready,
 * then gone, then finished. Cancellation is deliberately <em>not</em> here - it is one action a
 * planner and a dispatcher share, reachable from a draft trip and from a committed one, and it
 * lives with the code that releases the orders ({@code TripService.cancel}).
 *
 * <p><b>The transition table is not restated here.</b> Every action asks
 * {@link TripStatus#canTransitionTo} and refuses with a message naming both states. That keeps
 * "which move is legal" a single fact in {@code planning.domain}, testable without Spring, rather
 * than three {@code if} statements that could disagree with each other and with migration V25's
 * CHECK constraints.
 *
 * <p><b>Idempotency.</b> A trip already in the state an action would produce is returned
 * unchanged: no second event, no second audit row, no error. This is checked <em>before</em> the
 * version is, on purpose - a dispatcher whose request timed out and who pressed the button again
 * is holding a stale version by definition, and answering "someone else changed this, reload" to
 * a retry of an operation that already succeeded is a worse lie than accepting it. It costs
 * nothing in safety: the intent was reached, and reaching it twice is not a different outcome.
 * Every other conflict - a genuinely competing edit, an illegal move - still fails.
 *
 * <p><b>Concurrency.</b> Every action takes the trip's row lock first, the same serialization
 * point {@code TripService} uses, so two dispatchers cannot both read {@code READY_FOR_DISPATCH}
 * and both write a departure.
 */
@Service
public class TripExecutionService {

    /**
     * How far into the future an operator-supplied time may sit before it is refused. Not zero:
     * the browser sends the clock of the machine it runs on, and a workstation a few seconds ahead
     * of the server must not make "the truck is leaving now" unrecordable. Not generous either - a
     * departure an hour from now is a typo, not a clock.
     */
    private static final Duration CLOCK_SKEW_TOLERANCE = Duration.ofMinutes(5);

    private final TripRepository tripRepository;
    /** Being made ready re-checks the vehicle and the driver; the carrier and the calendar wait for the gate. */
    private static final Set<DispatchReadiness.Check> READY_CHECKS =
            EnumSet.of(DispatchReadiness.Check.VEHICLE_OPERABLE, DispatchReadiness.Check.DRIVER_OPERABLE);

    private final DispatchReadiness readiness;
    private final CompanySettingsPort companySettings;
    private final AuditRecorder auditRecorder;
    private final ShipmentEventPublisher events;
    private final TripTenderService tenders;
    private final TripAlertPublisher alerts;
    private final TripViewAssembler assembler;
    private final OrderExecutionPropagator orderExecution;
    private final AuditActorProvider auditActorProvider;
    /**
     * A read-only transaction of its own, for the office-view readiness check of a driver's start (ADR-044);
     * null in unit tests built without one, where the check runs in the caller's transaction.
     */
    private final TransactionTemplate officeViewRead;

    /** The label the office-view readiness read runs under (a machine context with no permission). */
    static final String DRIVER_START_READINESS = "driver-start-readiness";

    @SuppressWarnings("java:S107")
    public TripExecutionService(TripRepository tripRepository, DispatchReadiness readiness,
            CompanySettingsPort companySettings, AuditRecorder auditRecorder, ShipmentEventPublisher events, TripTenderService tenders,
            TripAlertPublisher alerts, TripViewAssembler assembler, OrderExecutionPropagator orderExecution,
            AuditActorProvider auditActorProvider, PlatformTransactionManager transactionManager) {
        if (transactionManager == null) {
            this.officeViewRead = null;
        } else {
            this.officeViewRead = new TransactionTemplate(transactionManager);
            this.officeViewRead.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.officeViewRead.setReadOnly(true);
        }
        this.tripRepository = tripRepository;
        this.readiness = readiness;
        this.companySettings = companySettings;
        this.auditRecorder = auditRecorder;
        this.events = events;
        this.tenders = tenders;
        this.alerts = alerts;
        this.assembler = assembler;
        this.orderExecution = orderExecution;
        this.auditActorProvider = auditActorProvider;
    }

    /**
     * {@code CONFIRMED → READY_FOR_DISPATCH}: the shipment is loaded, its paperwork is done and it
     * is waiting for a driver.
     *
     * <p>The vehicle is re-checked here and not only at confirmation. Confirmation may have been
     * yesterday, and a truck that has since gone into maintenance must not be declared ready to
     * leave - the same reasoning {@code PlanningRunService.confirm} gives for revalidating
     * everything instead of trusting the board.
     */
    @Transactional
    public TripDetailView markReadyForDispatch(CompanyScope scope, UUID tripId, TripExecutionRequest request) {
        return transition(scope, tripId, TripStatus.READY_FOR_DISPATCH, request, ShipmentEventType.SHIPMENT_READY,
                (trip, occurredAt) -> {
                    requireReady(scope, trip, occurredAt, READY_CHECKS);
                    requireNotBefore(occurredAt, trip.confirmedAt(), "before the trip was confirmed");
                    trip.markReadyForDispatch(occurredAt, auditActorProvider.requireAppUserId());
                });
    }

    /**
     * {@code READY_FOR_DISPATCH → IN_TRANSIT}: the vehicle has left. Records the real departure
     * beside the planned one rather than over it.
     *
     * <p>Any carrier tender still open on the shipment is withdrawn here (migration V31). Departure
     * is where an offer stops meaning anything - the truck went, so there is nothing left to accept
     * - and an offer left live would sit in the carrier's queue forever and occupy the trip's one
     * live tender slot. Not a refusal: a shipment leaving before its carrier answered is an ordinary
     * bad day, not an illegal state, and refusing to dispatch over it would stop a truck that is
     * already loaded.
     */
    @Transactional
    public TripDetailView dispatch(CompanyScope scope, UUID tripId, TripExecutionRequest request) {
        DispatchConfirmationMode mode = companySettings.settingsOf(scope.companyId()).dispatchConfirmationMode();
        String overrideReason = blankToNull(request.overrideReason());
        DispatchSource source = mode.manualMayDispatch() ? DispatchSource.OPERATOR : DispatchSource.OPERATOR_OVERRIDE;
        TripDetailView dispatched = transition(scope, tripId, TripStatus.IN_TRANSIT, request,
                ShipmentEventType.SHIPMENT_DISPATCHED,
                (trip, occurredAt) -> {
                    // After the idempotent early return in transition(): a trip the warehouse
                    // already dispatched answers a late click with its state, not with a refusal.
                    if (source == DispatchSource.OPERATOR_OVERRIDE) {
                        requireOverride(scope, trip, overrideReason);
                    }
                    requireReady(scope, trip, occurredAt, DispatchReadiness.ALL);
                    requireNotBefore(occurredAt, trip.readyAt(), "before the trip was made ready");
                    trip.dispatch(occurredAt, auditActorProvider.requireAppUserId(), source);
                    if (source == DispatchSource.OPERATOR_OVERRIDE) {
                        auditRecorder.record(scope, AuditAggregateType.SHIPMENT, tripId,
                                AuditAction.DISPATCH_OVERRIDDEN,
                                Map.of("reason", overrideReason, "dispatchConfirmationMode", mode.name()));
                    }
                },
                source == DispatchSource.OPERATOR_OVERRIDE && overrideReason != null
                        ? Map.of("dispatchSource", source.name(), "overrideReason", overrideReason)
                        : Map.of("dispatchSource", source.name()),
                source == DispatchSource.OPERATOR_OVERRIDE && overrideReason != null
                        ? "Dispatch override: " + overrideReason
                        : null);
        tripRepository.findByIdAndCompanyId(tripId, scope.companyId()).ifPresent(trip -> {
            tenders.withdrawOpen(scope, trip, "Shipment " + trip.shipmentNumber()
                    + " departed before the carrier answered.");
            orderExecution.dispatched(scope, trip);
        });
        return dispatched;
    }

    /**
     * A warehouse system's dispatch document moves a committed trip to {@code IN_TRANSIT}
     * (ADR-013 section 3), attributed to its credential. Runs inside the caller's transaction, on a
     * trip the caller has already locked; the caller has decided the mode allows it and that no
     * database invariant would refuse it.
     *
     * <p>From {@code CONFIRMED} it takes two legal steps in one transaction - ready, then dispatch -
     * and publishes both of the existing events; {@code CONFIRMED -> IN_TRANSIT} stays illegal. Both
     * are stamped with the document's {@code actualDispatchAt}. The dispatch checks of
     * {@link DispatchReadiness} are <em>not</em> applied here: the truck has already left, and
     * the caller records each failed check on the document instead of refusing the fact.
     *
     * <p>A tender still live on the trip is left alone: withdrawing one writes a person into
     * {@code cancelled_by}, and a credential is not a person. The caller reports it.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void applyWarehouseDispatch(CompanyScope scope, Trip trip, OffsetDateTime actualDispatchAt,
            UUID integrationClientId) {
        Map<String, Object> metadata = new java.util.LinkedHashMap<>();
        metadata.put("tripNumber", trip.tripNumber());
        metadata.put("planningDate", trip.planningDate().toString());
        metadata.put("dispatchSource", DispatchSource.INTEGRATION.name());
        if (trip.status() == TripStatus.CONFIRMED) {
            trip.markReadyForDispatchByIntegration(actualDispatchAt, integrationClientId);
            Trip ready = save(trip);
            events.publish(scope, ready, ShipmentEventType.SHIPMENT_READY, actualDispatchAt, metadata);
        }
        trip.dispatchByIntegration(actualDispatchAt, integrationClientId);
        Trip dispatched = save(trip);
        events.publish(scope, dispatched, ShipmentEventType.SHIPMENT_DISPATCHED, actualDispatchAt, metadata);
        announce(scope, dispatched, ShipmentEventType.SHIPMENT_DISPATCHED, actualDispatchAt);
        orderExecution.dispatched(scope, dispatched);
    }

    /**
     * The trip's driver starts it from the portal or the app (ADR-044): the office's dispatch, attributed to
     * the driver as {@link DispatchSource#DRIVER}. Runs inside the caller's transaction, on a trip the
     * caller has already locked and found startable ({@link TripStartPolicy}: the mode, the company switch,
     * a vehicle and a driver, the load check).
     *
     * <p><b>The same transitions and side effects as {@link #dispatch}</b>, not a second implementation:
     * from {@code CONFIRMED} it takes the ready step and then the dispatch (two legal steps, as an external
     * dispatch does; {@code CONFIRMED -> IN_TRANSIT} stays illegal), publishing {@code SHIPMENT_READY} and
     * {@code SHIPMENT_DISPATCHED} to the outbox, the webhooks, the audit and the timeline; the departure
     * alerts and with them the customer's «despachado» notice (ADR-032); an open tender is withdrawn; the
     * orders move to execution. All of {@link DispatchReadiness}'s checks apply and refuse with the office's
     * own sentence - read from the office's view, because a carrier session cannot see the fleet's
     * compliance file and would pass a check it cannot read.
     *
     * @param startedAt when the driver tapped «Iniciar viaje» (the phone's time, kept through offline);
     *     null means now; more than five minutes ahead of the server is refused, as for the office
     * @param odometerKm the odometer the driver typed, or null
     * @param position where the phone was, or null; kept on the timeline and the audit, never a lifecycle
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void startByDriver(CompanyScope scope, Trip trip, OffsetDateTime startedAt, java.math.BigDecimal odometerKm,
            com.ebim.tms.shared.reference.GeoPoint position) {
        if (trip.status() != TripStatus.CONFIRMED && trip.status() != TripStatus.READY_FOR_DISPATCH) {
            throw new ConflictException("Trip " + trip.tripNumber() + " is " + trip.status()
                    + " and cannot be started.");
        }
        OffsetDateTime occurredAt = resolveOccurredAt(startedAt);
        requireReadyAsOffice(scope, trip, occurredAt);
        UUID actorId = auditActorProvider.requireAppUserId();

        Map<String, Object> metadata = new java.util.LinkedHashMap<>();
        metadata.put("tripNumber", trip.tripNumber());
        metadata.put("planningDate", trip.planningDate().toString());
        metadata.put("dispatchSource", DispatchSource.DRIVER.name());
        if (odometerKm != null) {
            metadata.put("startOdometerKm", odometerKm.toPlainString());
        }
        if (position != null) {
            metadata.put("latitude", position.latitude());
            metadata.put("longitude", position.longitude());
        }
        if (trip.status() == TripStatus.CONFIRMED) {
            requireNotBefore(occurredAt, trip.confirmedAt(), "before the trip was confirmed");
            trip.markReadyForDispatch(occurredAt, actorId);
            Trip ready = save(trip);
            events.publish(scope, ready, ShipmentEventType.SHIPMENT_READY, occurredAt, metadata);
        } else {
            requireNotBefore(occurredAt, trip.readyAt(), "before the trip was made ready");
        }
        trip.dispatch(occurredAt, actorId, DispatchSource.DRIVER);
        trip.recordStartOdometer(odometerKm);
        Trip dispatched = save(trip);
        events.publish(scope, dispatched, ShipmentEventType.SHIPMENT_DISPATCHED, occurredAt, metadata);
        announce(scope, dispatched, ShipmentEventType.SHIPMENT_DISPATCHED, occurredAt);
        tenders.withdrawOpen(scope, dispatched, "Shipment " + dispatched.shipmentNumber()
                + " departed before the carrier answered.");
        orderExecution.dispatched(scope, dispatched);
    }

    /**
     * {@link DispatchReadiness} for a driver's start, answered from the office's view of the company: in a
     * read-only transaction of its own, as a machine context with the company and no carrier, no driver and
     * no permission ({@link CompanyScope#withoutCarrier}), the pattern {@code JdbcAiUsageLedger} uses for its
     * company-wide sum. Nothing is written there; the dispatch itself stays in the driver's transaction,
     * under the driver's own Row Level Security.
     */
    private void requireReadyAsOffice(CompanyScope scope, Trip trip, OffsetDateTime at) {
        List<DispatchReadiness.Blocker> blockers;
        if (scope.isCarrierScoped() && officeViewRead != null) {
            CompanyScope office = scope.withoutCarrier();
            blockers = SystemJobAuthentication.runAs(office, DRIVER_START_READINESS,
                    () -> officeViewRead.execute(status -> readiness.evaluate(office, trip, at, DispatchReadiness.ALL)));
        } else {
            blockers = readiness.evaluate(scope, trip, at, DispatchReadiness.ALL);
        }
        if (blockers != null && !blockers.isEmpty()) {
            throw new ConflictException(blockers.get(0).message());
        }
    }

    /**
     * {@code IN_TRANSIT → COMPLETED}: the trip is over and the vehicle is released.
     *
     * <p>Every stop must have been resolved first (migration V27): completed, skipped or failed. A
     * trip closed over three stops nobody ever touched is a day that <em>looks</em> finished, and
     * the whole reason per-stop execution exists is to stop that being recordable. There is no
     * override flag - a stop that genuinely should not be counted is skipped, which takes a typed
     * reason and is the honest way to say so.
     *
     * <p><b>Closes out the orders it carried</b> (migration V36): each one moves to
     * {@code DELIVERED}, {@code PARTIALLY_DELIVERED} or {@code DELIVERY_FAILED} according to what
     * {@code tms.order_delivery} says about it at this moment. Planning still does not decide what
     * a fact means for an order - it reports the fulfilment through {@code OrderPlanningPort} and
     * the orders module maps it, the same direction {@code allocate} runs in. An order with
     * nothing recorded closes as failed, which is both the honest reading and the reopenable one.
     * See {@link OrderExecutionPropagator}.
     */
    @Transactional
    public TripDetailView complete(CompanyScope scope, UUID tripId, TripExecutionRequest request) {
        TripDetailView completed = transition(scope, tripId, TripStatus.COMPLETED, request,
                ShipmentEventType.SHIPMENT_COMPLETED,
                (trip, occurredAt) -> {
                    requireEveryStopResolved(trip);
                    requireNotBefore(occurredAt, trip.actualDepartureAt(), "before the vehicle departed");
                    trip.complete(occurredAt, auditActorProvider.requireAppUserId());
                });
        tripRepository.findByIdAndCompanyId(tripId, scope.companyId())
                .ifPresent(trip -> orderExecution.closedOut(scope, trip));
        return completed;
    }

    /**
     * The caller-facing half of the "a finished trip has no outstanding stop" rule, naming the
     * stops so a dispatcher knows what to go and do. {@code Trip.complete} asserts the same rule
     * again as a last line of defense.
     */
    private static void requireEveryStopResolved(Trip trip) {
        List<TripStop> outstanding = trip.unresolvedStops();
        if (outstanding.isEmpty()) {
            return;
        }
        String sequences = outstanding.stream()
                .map(stop -> String.valueOf(stop.sequence()))
                .collect(Collectors.joining(", "));
        throw new ConflictException("Trip " + trip.tripNumber() + " cannot be completed: stop"
                + (outstanding.size() == 1 ? " " : "s ") + sequences
                + (outstanding.size() == 1 ? " has" : " have") + " not been resolved yet.");
    }

    /**
     * The shape every execution action shares: lock, answer a retry, check the version, check the
     * move, apply it, publish it.
     *
     * @param apply the action's own rules and its call to the entity - run after the transition
     *     has been found legal and before anything is published
     */
    private TripDetailView transition(CompanyScope scope, UUID tripId, TripStatus target,
            TripExecutionRequest request, ShipmentEventType eventType, BiConsumer<Trip, OffsetDateTime> apply) {
        return transition(scope, tripId, target, request, eventType, apply, Map.of(), null);
    }

    private TripDetailView transition(CompanyScope scope, UUID tripId, TripStatus target,
            TripExecutionRequest request, ShipmentEventType eventType, BiConsumer<Trip, OffsetDateTime> apply,
            Map<String, Object> extraMetadata, String timelineNotes) {
        Trip trip = tripRepository.findByIdAndCompanyIdForUpdate(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));

        // Before the version check - see the class comment on idempotency.
        if (trip.status() == target) {
            return assembler.toDetail(trip, scope.companyId());
        }
        requireCurrentVersion(trip, request.version());
        requireLegalTransition(trip, target);

        OffsetDateTime occurredAt = resolveOccurredAt(request.occurredAt());
        apply.accept(trip, occurredAt);

        Trip saved = save(trip);
        Map<String, Object> metadata = new java.util.LinkedHashMap<>();
        metadata.put("tripNumber", saved.tripNumber());
        metadata.put("planningDate", saved.planningDate().toString());
        metadata.putAll(extraMetadata);
        if (timelineNotes == null) {
            events.publish(scope, saved, eventType, occurredAt, metadata);
        } else {
            events.publish(scope, saved, null, eventType, occurredAt, metadata, timelineNotes);
        }
        announce(scope, saved, eventType, occurredAt);
        return assembler.toDetail(saved, scope.companyId());
    }

    /**
     * The fourth audience, and the only one that is not told about every transition: the alert bell
     * (migration V32).
     *
     * <p>Two of the three transitions produce one. {@code READY_FOR_DISPATCH} produces none on
     * purpose - a shipment declared ready is the plan going right, and an alert per shipment per
     * ordinary step is how a bell gets ignored. A departure is the exception V75 makes: "has it
     * left?" is asked often enough to be worth an informational alert. Whether it is also late
     * enough to be worth a warning is {@code TripAlertPublisher}'s question, not this one's, so
     * that the bell and the control tower judge lateness with the same rule.
     *
     * <p>Raised here rather than inside {@link ShipmentEventPublisher} with the other three
     * audiences, deliberately: that class publishes one fact to everybody who must hear it, and an
     * alert is not that. Two of the seven alert types are keyed on a tender and on a delivery, rows
     * the publisher does not hold, so putting some there and some here would be worse than putting
     * each at the call site that has the typed fact.
     */
    private void announce(CompanyScope scope, Trip trip, ShipmentEventType eventType, OffsetDateTime occurredAt) {
        switch (eventType) {
            case SHIPMENT_DISPATCHED -> {
                alerts.dispatched(scope, trip, occurredAt);
                alerts.departed(scope, trip, occurredAt);
            }
            case SHIPMENT_COMPLETED -> alerts.completed(scope, trip, occurredAt);
            default -> {
                // Every other transition this service can publish is the plan going right.
            }
        }
    }

    /**
     * The caller-facing half of the transition table. {@link Trip} asserts the same rule again and
     * throws {@link IllegalStateException} if it is ever reached without this check - that one is a
     * defect report, this one is the sentence a dispatcher reads.
     */
    private static void requireLegalTransition(Trip trip, TripStatus target) {
        if (!trip.status().canTransitionTo(target)) {
            throw new ConflictException("Trip " + trip.tripNumber() + " is " + trip.status()
                    + " and cannot move to " + target + ".");
        }
    }

    /**
     * Defaults an omitted time to now and refuses one in the future. A shipment cannot have
     * departed at a time that has not happened yet, and accepting one would put a report's
     * "average delay" permanently out of reach of correction.
     */
    private static OffsetDateTime resolveOccurredAt(OffsetDateTime requested) {
        OffsetDateTime now = OffsetDateTime.now();
        if (requested == null) {
            return now;
        }
        if (requested.isAfter(now.plus(CLOCK_SKEW_TOLERANCE))) {
            throw new InvalidRequestException("occurredAt cannot be in the future.");
        }
        return requested;
    }

    /**
     * The override of ADR-013 section 4: a company in {@code EXTERNAL_REQUIRED} dispatches by hand
     * only with a reason and the permission. Without a reason the answer is the specific 409 a
     * client can act on; with a reason but without the permission it is 403. The service checks
     * the permission, never a role name.
     */
    private static void requireOverride(CompanyScope scope, Trip trip, String overrideReason) {
        if (overrideReason == null) {
            throw new DispatchRequiresExternalConfirmationException("Trip " + trip.tripNumber() + " ("
                    + trip.shipmentNumber() + ") is dispatched by the warehouse's confirmation in this company. "
                    + "Wait for it, or dispatch with an override reason if you hold "
                    + Permission.PLANNING_TRIP_DISPATCH_OVERRIDE.code() + ".");
        }
        if (!scope.has(Permission.PLANNING_TRIP_DISPATCH_OVERRIDE)) {
            throw new AccessDeniedException("Dispatching past the warehouse's confirmation needs "
                    + Permission.PLANNING_TRIP_DISPATCH_OVERRIDE.code() + ".");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /**
     * Refuses with the first blocker {@link DispatchReadiness} finds among {@code checks}: the
     * sentence the gate has always shown, now written in one place (ADR-013 section 12).
     */
    private void requireReady(CompanyScope scope, Trip trip, OffsetDateTime at, Set<DispatchReadiness.Check> checks) {
        List<DispatchReadiness.Blocker> blockers = readiness.evaluate(scope, trip, at, checks);
        if (!blockers.isEmpty()) {
            throw new ConflictException(blockers.get(0).message());
        }
    }

    /**
     * Time only moves forward through the lifecycle. {@code earlier} is null on any trip whose
     * previous step recorded no time, in which case there is nothing to compare against and
     * nothing to refuse.
     */
    private static void requireNotBefore(OffsetDateTime occurredAt, OffsetDateTime earlier, String what) {
        if (earlier != null && occurredAt.isBefore(earlier)) {
            throw new InvalidRequestException("occurredAt cannot be " + what + " (" + earlier + ").");
        }
    }

    private static void requireCurrentVersion(Trip trip, Long requested) {
        if (requested == null) {
            throw new InvalidRequestException("version is required to modify a trip.");
        }
        if (requested != trip.version()) {
            throw new ConflictException(
                    "This trip was changed by someone else since it was loaded. Reload and try again.");
        }
    }

    private Trip save(Trip trip) {
        try {
            return tripRepository.saveAndFlush(trip);
        } catch (ObjectOptimisticLockingFailureException raced) {
            throw new ConflictException(
                    "This trip was changed by someone else since it was loaded. Reload and try again.");
        }
    }
}
