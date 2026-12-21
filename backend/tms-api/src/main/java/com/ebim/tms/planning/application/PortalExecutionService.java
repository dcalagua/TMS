package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.port.OrderDeliveryStorePort;
import com.ebim.tms.planning.application.port.PortalActionReceiptStorePort;
import com.ebim.tms.planning.application.port.TripOrderAssignmentStorePort;
import com.ebim.tms.planning.application.port.TripStorePort;
import com.ebim.tms.planning.domain.AssignmentStatus;
import com.ebim.tms.planning.domain.DeliveryResult;
import com.ebim.tms.planning.domain.EvidenceType;
import com.ebim.tms.planning.domain.OrderDelivery;
import com.ebim.tms.planning.domain.PortalAction;
import com.ebim.tms.planning.domain.PortalActionReceipt;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripOrderAssignment;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.DispatchRequiresExternalConfirmationException;
import com.ebim.tms.shared.api.DriverStartDisabledException;
import com.ebim.tms.shared.api.IdempotencyConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.OrderAmounts;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stop execution and proof of delivery from the carrier portal (V70, ADR-018 addendum).
 *
 * <p><b>Not a second implementation.</b> Every action delegates to the service the office uses -
 * {@link TripStopExecutionService} for the stop's transition table, {@link TripDeliveryService}
 * for the delivery result and its quantity ceilings, {@link DeliveryEvidenceService} for the
 * photos and the signature, {@link TripExceptionService} for incidents - inside one transaction.
 * The same rules refuse the same requests, the same events are published (the warehouse webhook
 * {@code DELIVERY_RESULT_RECORDED} included), and the recorders stamp the source
 * {@code CARRIER_PORTAL} because the scope is carrier-scoped. What this class adds is only what the
 * portal needs on top:
 *
 * <ul>
 *   <li><b>the carrier boundary</b>: the trip must be one of the caller's carrier's dispatched trips
 *       ({@link PortalTripService#visibleTrip}, one 404 for "not yours" and "does not exist"), and the
 *       V70 policies narrow every statement again in the database;</li>
 *   <li><b>the window</b>: a carrier acts on a trip that is on the road ({@code IN_TRANSIT}) and at no
 *       other time. Once the office closes the trip out, corrections are the office's;</li>
 *   <li><b>idempotency</b> (ADR-018 section 5): every action carries an {@code Idempotency-Key}, kept in
 *       {@code tms.portal_action_receipt} with the action and its target. A replay - the offline queue
 *       resending something the server did receive - is answered with the current trip and records
 *       nothing; the same key on another action or target is a 409;</li>
 *   <li><b>a delivery in one request</b>: the result, the refused amounts of a partial delivery and its
 *       evidence travel together, so a phone with no signal queues one entry rather than a chain whose
 *       second half needs an id the first has not returned yet.</li>
 * </ul>
 *
 * <p>The trip's row lock is taken before the receipt is looked up, so the same request sent twice at
 * once serialises here and the second one answers from the first.
 */
@Service
public class PortalExecutionService {

    static final int MAX_KEY = 128;
    static final int MAX_PHOTOS = 5;
    /** The actions the V82 load check gates when the company requires it. */
    private static final Set<PortalAction> STOP_ACTIONS = EnumSet.of(PortalAction.STOP_ARRIVE,
            PortalAction.STOP_START_SERVICE, PortalAction.STOP_COMPLETE, PortalAction.STOP_FAIL);

    private final PortalTripService portal;
    private final TripStorePort trips;
    private final PortalActionReceiptStorePort receipts;
    private final TripStopExecutionService stopExecution;
    private final TripDeliveryService deliveries;
    private final DeliveryEvidenceService evidence;
    private final TripExceptionService exceptions;
    private final TripOrderAssignmentStorePort assignments;
    private final OrderDeliveryStorePort orderDeliveries;
    private final AuditActorProvider actors;
    private final Clock clock;
    private final TripLoadCheckService loadChecks;
    private final IncidentEvidenceService incidentEvidence;
    private final VideoEvidenceGate videoGate;
    private final CodCollectionService collections;
    private final TripStartPolicy startPolicy;
    private final TripExecutionService tripExecution;

    @SuppressWarnings("java:S107")
    public PortalExecutionService(PortalTripService portal, TripStorePort trips,
            PortalActionReceiptStorePort receipts, TripStopExecutionService stopExecution,
            TripDeliveryService deliveries, DeliveryEvidenceService evidence, TripExceptionService exceptions,
            TripOrderAssignmentStorePort assignments, OrderDeliveryStorePort orderDeliveries,
            AuditActorProvider actors, Clock clock, TripLoadCheckService loadChecks,
            IncidentEvidenceService incidentEvidence, VideoEvidenceGate videoGate, CodCollectionService collections,
            TripStartPolicy startPolicy, TripExecutionService tripExecution) {
        this.startPolicy = startPolicy;
        this.tripExecution = tripExecution;
        this.collections = collections;
        this.incidentEvidence = incidentEvidence;
        this.videoGate = videoGate;
        this.portal = portal;
        this.trips = trips;
        this.receipts = receipts;
        this.stopExecution = stopExecution;
        this.deliveries = deliveries;
        this.evidence = evidence;
        this.exceptions = exceptions;
        this.assignments = assignments;
        this.orderDeliveries = orderDeliveries;
        this.actors = actors;
        this.clock = clock;
        this.loadChecks = loadChecks;
    }

    /** The vehicle is at the stop, with the phone's position when the browser gave one (V75). */
    @Transactional
    public PortalTripDetailView arrive(CompanyScope scope, UUID tripId, UUID stopId, String idempotencyKey,
            PortalArrivalRequest request) {
        GeoPoint position = request.position();
        return execute(scope, tripId, stopId, null, PortalAction.STOP_ARRIVE, idempotencyKey,
                () -> stopExecution.arrive(scope, tripId, stopId, request.toStopRequest(), position));
    }

    /** Unloading has started. Optional, as in the office: arrival may go straight to completion. */
    @Transactional
    public PortalTripDetailView startService(CompanyScope scope, UUID tripId, UUID stopId, String idempotencyKey,
            TripStopExecutionRequest request) {
        return execute(scope, tripId, stopId, null, PortalAction.STOP_START_SERVICE, idempotencyKey,
                () -> stopExecution.startService(scope, tripId, stopId, request));
    }

    /** Served and left. */
    @Transactional
    public PortalTripDetailView complete(CompanyScope scope, UUID tripId, UUID stopId, String idempotencyKey,
            TripStopExecutionRequest request) {
        return execute(scope, tripId, stopId, null, PortalAction.STOP_COMPLETE, idempotencyKey,
                () -> stopExecution.complete(scope, tripId, stopId, request));
    }

    /** Attempted and not served, with a typed reason - which opens the exception, as in the office. */
    @Transactional
    public PortalTripDetailView fail(CompanyScope scope, UUID tripId, UUID stopId, String idempotencyKey,
            TripStopFailureRequest request) {
        return fail(scope, tripId, stopId, idempotencyKey, request, null);
    }

    /**
     * The same, with a video of what the driver found (V88): attached to the incident the failure opens,
     * in the same transaction. The video is sniffed before anything is written.
     */
    @Transactional
    public PortalTripDetailView fail(CompanyScope scope, UUID tripId, UUID stopId, String idempotencyKey,
            TripStopFailureRequest request, EvidenceUpload video) {
        return execute(scope, tripId, stopId, null, PortalAction.STOP_FAIL, idempotencyKey, () -> {
            EvidenceUpload checked = video == null ? null : incidentEvidence.requireVideo(video);
            stopExecution.fail(scope, tripId, stopId, request);
            if (checked != null && request.exceptionType() != null) {
                incidentEvidence.attachToOpenIncident(scope, tripId, stopId, request.exceptionType(), checked);
            }
        });
    }

    /** A problem on the trip or one of its stops. */
    @Transactional
    public PortalTripDetailView reportIncident(CompanyScope scope, UUID tripId, String idempotencyKey,
            TripExceptionRequest request) {
        return reportIncident(scope, tripId, idempotencyKey, request, null);
    }

    /** The same, with a video of the problem (V88), attached to the incident in the same transaction. */
    @Transactional
    public PortalTripDetailView reportIncident(CompanyScope scope, UUID tripId, String idempotencyKey,
            TripExceptionRequest request, EvidenceUpload video) {
        return execute(scope, tripId, request.tripStopId(), null, PortalAction.INCIDENT_REPORT, idempotencyKey,
                () -> {
                    EvidenceUpload checked = video == null ? null : incidentEvidence.requireVideo(video);
                    exceptions.report(scope, tripId, request);
                    if (checked != null) {
                        incidentEvidence.attachToOpenIncident(scope, tripId, request.tripStopId(),
                                request.exceptionType(), checked);
                    }
                });
    }

    /**
     * What happened to one order at one stop, with its evidence.
     *
     * <p>Every file is checked before anything is written, so one bad photo stores nothing. The
     * result goes through {@link TripDeliveryService#record} and each file through
     * {@link DeliveryEvidenceService#attach}, both joining this transaction.
     */
    @Transactional
    public PortalTripDetailView recordDelivery(CompanyScope scope, UUID tripId, UUID stopId, UUID orderId,
            String idempotencyKey, PortalDeliveryCommand command) {
        return recordDelivery(scope, tripId, stopId, orderId, idempotencyKey, command, null);
    }

    /**
     * The same, with the payment taken at the door in the same request (V93, ADR-041): one offline entry
     * for "delivered and paid", and the «Entregado» message - composed after this commits - already sees
     * the amount. The collection is held to {@link CodCollectionService}'s rules after the result is
     * recorded; a refused collection rolls the delivery back with it, so the driver corrects one entry.
     */
    @Transactional
    public PortalTripDetailView recordDelivery(CompanyScope scope, UUID tripId, UUID stopId, UUID orderId,
            String idempotencyKey, PortalDeliveryCommand command, CodCollectionService.CollectionCommand collection) {
        return execute(scope, tripId, stopId, orderId, PortalAction.DELIVERY_RECORD, idempotencyKey, () -> {
            PortalDeliveryCommand checked = requireEvidenceAcceptable(command);
            DeliveryResultRequest request = toRequest(scope, tripId, orderId, checked);
            deliveries.record(scope, tripId, stopId, orderId, request);
            if (command.hasEvidence()) {
                OrderDelivery delivery = orderDeliveries
                        .findByCompanyIdAndTripStopIdAndOrderId(scope.companyId(), stopId, orderId)
                        .orElseThrow(() -> new IllegalStateException("the delivery just recorded is not there"));
                for (EvidenceUpload photo : command.photos()) {
                    evidence.attach(scope, tripId, delivery.id(), EvidenceType.PHOTO, null, photo);
                }
                if (command.signature() != null) {
                    evidence.attach(scope, tripId, delivery.id(), EvidenceType.SIGNATURE, null, command.signature());
                }
                if (checked.video() != null) {
                    evidence.attach(scope, tripId, delivery.id(), EvidenceType.VIDEO, null, checked.video());
                }
            }
            if (collection != null) {
                Trip trip = trips.findByIdAndCompanyId(tripId, scope.companyId()).orElseThrow();
                collections.collect(scope, trip, stopId, orderId, collection,
                        CodCollectionService.Source.CARRIER_PORTAL);
            }
        });
    }

    /**
     * A payment taken at the door for an order already delivered at this stop (V93, ADR-041): the second
     * payment of a split one, or the money that arrived after the goods. Same window, boundary and
     * idempotency as every portal action.
     */
    @Transactional
    public PortalTripDetailView collect(CompanyScope scope, UUID tripId, UUID stopId, UUID orderId,
            String idempotencyKey, CodCollectionService.CollectionCommand command) {
        return execute(scope, tripId, stopId, orderId, PortalAction.COD_COLLECT, idempotencyKey, () -> {
            Trip trip = trips.findByIdAndCompanyId(tripId, scope.companyId()).orElseThrow();
            collections.collect(scope, trip, stopId, orderId, command, CodCollectionService.Source.CARRIER_PORTAL);
        });
    }

    /**
     * A payment taken at a stop for a collection task - a debt without a delivery, e.g. an earlier invoice
     * (V98, ADR-046). Same window, boundary and idempotency as every portal action; the receipt names the
     * task, so the same key cannot be replayed onto another task of the same stop.
     */
    @Transactional
    public PortalTripDetailView collectTask(CompanyScope scope, UUID tripId, UUID stopId, UUID taskId,
            String idempotencyKey, CodCollectionService.CollectionCommand command) {
        return execute(scope, tripId, stopId, null, taskId, PortalAction.COD_TASK_COLLECT, idempotencyKey, () -> {
            Trip trip = trips.findByIdAndCompanyId(tripId, scope.companyId()).orElseThrow();
            collections.collectTask(scope, trip, stopId, taskId, command, CodCollectionService.Source.CARRIER_PORTAL);
        });
    }

    /**
     * «Iniciar viaje» (ADR-044): the trip's driver dispatches it from the portal or the app, in a company
     * that dispatches by hand ({@code MANUAL}) or by whichever comes first ({@code HYBRID}).
     *
     * <p>The portal's shape - carrier boundary (a driver reaches only their own trips), key, row lock,
     * replay - and then the company's rules ({@link TripStartPolicy}) in a fixed order, each with an answer
     * the app can act on: {@code EXTERNAL_REQUIRED} is the 409 {@code dispatch-requires-external-confirmation}
     * an office dispatch gets; the company switch off is the 409 {@code driver-start-disabled}; no vehicle, no
     * driver or the REQUIRED load check missing is a 409 {@code conflict}. The dispatch itself is the
     * office's ({@link TripExecutionService#startByDriver}): same transitions, same events, same checks.
     *
     * <p><b>First dispatch wins.</b> A trip already on the road - the warehouse's confirmation arrived first
     * in {@code HYBRID}, or the office dispatched it - answers this start with the current trip and keeps the
     * receipt, so the offline queue settles instead of failing; the later warehouse confirmation reconciles
     * against whichever departure was first (ADR-013 section 3), as it does today.
     */
    @Transactional
    public PortalTripDetailView start(CompanyScope scope, UUID tripId, String rawKey, PortalTripStartRequest request) {
        PortalTripService.requireCarrier(scope);
        String key = requireKey(rawKey);
        UUID actorId = actors.requireAppUserId();
        portal.visibleTrip(scope, tripId);
        Trip trip = trips.findByIdAndCompanyIdForUpdate(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));

        Optional<PortalActionReceipt> previous =
                receipts.findByCompanyIdAndAppUserIdAndIdempotencyKey(scope.companyId(), actorId, key);
        if (previous.isPresent()) {
            if (!previous.get().answersFor(PortalAction.TRIP_START, tripId, null, null)) {
                throw new IdempotencyConflictException(
                        "This Idempotency-Key was already used for another action. Send this one with a new key.");
            }
            return portal.detail(scope, tripId);
        }

        if (trip.status() == TripStatus.CONFIRMED || trip.status() == TripStatus.READY_FOR_DISPATCH) {
            TripStartPolicy.Assessment assessment = startPolicy.assess(scope, tripId, trip.vehicleId(),
                    trip.driverId());
            requireStartable(trip, assessment);
            tripExecution.startByDriver(scope, trip, request.startedAt(), request.odometer(), request.position());
        } else if (trip.status() != TripStatus.IN_TRANSIT && trip.status() != TripStatus.COMPLETED) {
            throw new ConflictException("Trip " + trip.shipmentNumber() + " is " + trip.status()
                    + " and cannot be started.");
        }
        // IN_TRANSIT or COMPLETED: somebody dispatched it first. The start is answered, not repeated.

        try {
            receipts.saveAndFlush(new PortalActionReceipt(scope.companyId(), tripId, null, null,
                    PortalAction.TRIP_START, actorId, key));
        } catch (DataIntegrityViolationException raced) {
            throw new IdempotencyConflictException("This action is already being recorded. Retry it.");
        }
        return portal.detail(scope, tripId);
    }

    /** The company's reasons, in the order the app's messages are most useful. */
    private static void requireStartable(Trip trip, TripStartPolicy.Assessment assessment) {
        java.util.List<TripStartPolicy.Blocker> blockers = assessment.blockers();
        if (blockers.contains(TripStartPolicy.Blocker.EXTERNAL_CONFIRMATION_REQUIRED)) {
            throw new DispatchRequiresExternalConfirmationException("Trip " + trip.shipmentNumber()
                    + " is dispatched by the warehouse's (or the ERP's) confirmation in this company. The driver"
                    + " cannot start it; wait for the confirmation.");
        }
        if (blockers.contains(TripStartPolicy.Blocker.DRIVER_START_DISABLED)) {
            throw new DriverStartDisabledException("This company does not let drivers start their trips. Ask the"
                    + " office to dispatch trip " + trip.shipmentNumber() + ".");
        }
        if (blockers.contains(TripStartPolicy.Blocker.NO_VEHICLE)) {
            throw new ConflictException("Trip " + trip.shipmentNumber() + " has no vehicle assigned.");
        }
        if (blockers.contains(TripStartPolicy.Blocker.NO_DRIVER)) {
            throw new ConflictException("Trip " + trip.shipmentNumber() + " has no driver assigned.");
        }
        if (blockers.contains(TripStartPolicy.Blocker.LOAD_CHECK_REQUIRED)) {
            throw new ConflictException("Confirm the load of trip " + trip.shipmentNumber()
                    + " before starting it.");
        }
    }

    /**
     * The shape every portal action shares: refuse a non-carrier, read the key, check the trip is
     * this carrier's, lock it, answer a replay, check it is on the road, act, keep the receipt.
     */
    private PortalTripDetailView execute(CompanyScope scope, UUID tripId, UUID stopId, UUID orderId,
            PortalAction action, String rawKey, Runnable work) {
        return execute(scope, tripId, stopId, orderId, null, action, rawKey, work);
    }

    private PortalTripDetailView execute(CompanyScope scope, UUID tripId, UUID stopId, UUID orderId, UUID taskId,
            PortalAction action, String rawKey, Runnable work) {
        PortalTripService.requireCarrier(scope);
        String key = requireKey(rawKey);
        UUID actorId = actors.requireAppUserId();
        portal.visibleTrip(scope, tripId);
        Trip trip = trips.findByIdAndCompanyIdForUpdate(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));

        Optional<PortalActionReceipt> previous =
                receipts.findByCompanyIdAndAppUserIdAndIdempotencyKey(scope.companyId(), actorId, key);
        if (previous.isPresent()) {
            if (!previous.get().answersFor(action, tripId, stopId, orderId, taskId)) {
                throw new IdempotencyConflictException(
                        "This Idempotency-Key was already used for another action. Send this one with a new key.");
            }
            return portal.detail(scope, tripId);
        }

        if (trip.status() != TripStatus.IN_TRANSIT) {
            throw new ConflictException("Trip " + trip.shipmentNumber() + " is " + trip.status()
                    + ": the portal records stops and deliveries only while it is on the road. Ask the office"
                    + " to correct it.");
        }
        if (STOP_ACTIONS.contains(action)) {
            // V82: with the company's load check REQUIRED, the driver confirms the load first.
            loadChecks.requireBeforeStopAction(scope, trip);
        }

        work.run();

        try {
            receipts.saveAndFlush(taskId == null
                    ? new PortalActionReceipt(scope.companyId(), tripId, stopId, orderId, action, actorId, key)
                    : PortalActionReceipt.forTask(scope.companyId(), tripId, stopId, taskId, actorId, key));
        } catch (DataIntegrityViolationException raced) {
            // uq_portal_action_receipt_key, lost to the same key arriving twice at once. The row lock
            // above makes this unreachable for one trip; a key reused across two trips at once ends
            // here, and the rollback takes this action with it.
            throw new IdempotencyConflictException("This action is already being recorded. Retry it.");
        }
        return portal.detail(scope, tripId);
    }

    /** @return the command, its video (if any) typed by its bytes: sniffed here, before anything is written */
    private PortalDeliveryCommand requireEvidenceAcceptable(PortalDeliveryCommand command) {
        if (!command.hasEvidence()) {
            return command;
        }
        if (!evidence.isEnabled()) {
            // 400 and not 503: no retry will help, and the offline queue must show it rather than
            // resend it forever. The result itself can be recorded without the files.
            throw new InvalidRequestException("This system does not store photos or signatures. Record the result"
                    + " without them.");
        }
        if (command.photos().size() > MAX_PHOTOS) {
            throw new InvalidRequestException("At most " + MAX_PHOTOS + " photos per delivery.");
        }
        command.photos().forEach(photo -> evidence.requireAcceptable(EvidenceType.PHOTO, photo));
        if (command.signature() != null) {
            evidence.requireAcceptable(EvidenceType.SIGNATURE, command.signature());
        }
        return command.video() == null ? command : command.withVideo(videoGate.sniffed(command.video()));
    }

    /**
     * The office's request, built from what a carrier types at the door.
     *
     * <p>The time defaults to now for every result that happened at a time, and is dropped for
     * {@code NOT_ATTEMPTED}, which has none. A partial delivery carries what the customer refused,
     * and the rest is derived from this trip's allocation for the order - the attempt is what was
     * loaded, the delivery what was not refused - so the driver types one figure, not nine, and
     * {@link TripDeliveryService}'s ceilings still apply to the result.
     */
    private DeliveryResultRequest toRequest(CompanyScope scope, UUID tripId, UUID orderId,
            PortalDeliveryCommand command) {
        DeliveryResult result = command.result();
        if (result == null) {
            throw new InvalidRequestException("result is required.");
        }
        OffsetDateTime deliveredAt = result.forbidsDeliveredAt() ? null
                : command.deliveredAt() != null ? command.deliveredAt() : OffsetDateTime.now(clock);

        DeliveryResultRequest.DeliveryQuantitiesRequest quantities = null;
        if (command.hasRefusedAmounts()) {
            if (result != DeliveryResult.PARTIAL) {
                throw new InvalidRequestException("Refused quantities are recorded only for a partial delivery.");
            }
            OrderAmounts allocated = assignments
                    .findByTripIdAndOrderIdAndStatus(tripId, orderId, AssignmentStatus.ACTIVE)
                    .filter(assignment -> assignment.companyId().equals(scope.companyId()))
                    .map(TripOrderAssignment::assigned)
                    .orElseThrow(() -> new ResourceNotFoundException("That order is not on this trip."));
            quantities = PortalDeliveryQuantities.fromRefused(allocated, command.refused());
        } else if (result == DeliveryResult.PARTIAL && command.refusedLines() == null) {
            // V75: the refused products are the other way to say it; TripDeliveryService derives the
            // kilos from them.
            throw new InvalidRequestException("Say what the customer refused to record a partial delivery.");
        }
        return new DeliveryResultRequest(result, deliveredAt, command.receiverName(), command.receiverDocument(),
                command.notes(), quantities, command.refusedLines());
    }

    private static String requireKey(String key) {
        if (key == null || key.isBlank()) {
            throw new InvalidRequestException("The Idempotency-Key header is required.");
        }
        String trimmed = key.trim();
        if (trimmed.length() > MAX_KEY) {
            throw new InvalidRequestException("The Idempotency-Key header must be at most " + MAX_KEY + " characters.");
        }
        return trimmed;
    }
}
