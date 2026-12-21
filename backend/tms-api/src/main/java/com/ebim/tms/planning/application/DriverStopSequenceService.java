package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.EnRouteOptimizationService.OnRoadResequence;
import com.ebim.tms.planning.application.EnRoutePlanner.StopState;
import com.ebim.tms.planning.application.SequenceOptimizationView.Plan;
import com.ebim.tms.planning.application.port.PortalActionReceiptStorePort;
import com.ebim.tms.planning.application.port.StopSequenceProposalStorePort;
import com.ebim.tms.planning.application.port.StopSequenceProposalStorePort.NewProposal;
import com.ebim.tms.planning.application.port.StopSequenceProposalStorePort.ProposalRow;
import com.ebim.tms.planning.application.port.StopSequenceProposalStorePort.Status;
import com.ebim.tms.planning.application.port.TripStorePort;
import com.ebim.tms.planning.domain.PortalAction;
import com.ebim.tms.planning.domain.PortalActionReceipt;
import com.ebim.tms.planning.domain.StopSchedule;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.planning.domain.TripStop;
import com.ebim.tms.shared.api.IdempotencyConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ProblemType;
import com.ebim.tms.shared.api.ProblemTypedException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.reference.DestinationLookupPort;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.LatestPositionPort;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.ReportedPosition;
import com.ebim.tms.shared.reference.RouteGeometryPort;
import com.ebim.tms.shared.reference.TravelEstimate;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.settings.DriverAppSettingsPort;
import com.ebim.tms.shared.settings.DriverStopReorderMode;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The driver's route, on a map, and the driver reordering their pending stops (ADR-045, amending ADR-034
 * and ADR-037: the driver is a person, and a person may reorder).
 *
 * <h2>No second formula</h2>
 *
 * <p>Everything is measured the way the office's en-route re-optimisation measures it (ADR-037): a
 * {@link RouteFrame} from {@link RouteFrameLoader} - legs from {@code RoutingPort} with their provenance, the
 * vehicle's start, the ADR-011 ETA engine. A saved order is written by
 * {@link EnRouteOptimizationService#resequenceOnRoad}, the office's own path: versioned, audited, ETAs
 * re-stamped from the vehicle, the ETA-moved customer notice of ADR-032 - with {@code sequence_source = DRIVER}.
 *
 * <h2>The company decides how much the driver decides</h2>
 *
 * <ul>
 *   <li>{@code FREE}: the order is applied at once, and the office reads it in the trip chat - a message
 *       written as the driver, so the bell rings as for anything the driver says.</li>
 *   <li>{@code APPROVAL}: a proposal ({@code tms.stop_sequence_proposal}); the office approves - re-validated
 *       and applied through the same path, the approver recorded - or rejects with a reason. The driver reads
 *       the answer in the chat and in the route.</li>
 *   <li>{@code DISABLED}: 409 {@code stop-reorder-disabled}.</li>
 * </ul>
 *
 * <h2>Only on the road, only what is pending</h2>
 *
 * <p>Before dispatch the plan - and the warehouse's loading order (ADR-013 section 9) - belong to the office:
 * 409 {@code stop-reorder-not-on-road}. Resolved stops, and the one the vehicle is at, stay in front as they
 * are; the driver sends a permutation of the PENDING ones. A stale version or a changed pending set is 409
 * {@code stop-sequence-changed}, as ADR-037's apply.
 */
@Service
public class DriverStopSequenceService {

    static final String REORDER_METRIC = "tms.planning.driver_stop_reorder";
    static final int MAX_PROPOSALS = 20;
    static final String SOURCE = "DRIVER";

    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm");

    private final PortalTripService portal;
    private final TripStorePort trips;
    private final RouteFrameLoader frames;
    private final EnRouteOptimizationService enRoute;
    private final TripMessageService messages;
    private final StopSequenceProposalStorePort proposals;
    private final PortalActionReceiptStorePort receipts;
    private final DriverAppSettingsPort settings;
    private final AuditActorProvider actors;
    private final AuditRecorder audit;
    private final RouteGeometryPort geometry;
    private final LatestPositionPort positions;
    private final MeterRegistry meterRegistry;
    private final TransactionTemplate readOnly;
    private final DestinationLookupPort destinations;

    @SuppressWarnings("java:S107")
    public DriverStopSequenceService(PortalTripService portal, TripStorePort trips, RouteFrameLoader frames,
            EnRouteOptimizationService enRoute, TripMessageService messages, StopSequenceProposalStorePort proposals,
            PortalActionReceiptStorePort receipts, DriverAppSettingsPort settings, AuditActorProvider actors,
            AuditRecorder audit, RouteGeometryPort geometry, LatestPositionPort positions,
            MeterRegistry meterRegistry, PlatformTransactionManager transactionManager,
            DestinationLookupPort destinations) {
        this.destinations = destinations;
        this.portal = portal;
        this.trips = trips;
        this.frames = frames;
        this.enRoute = enRoute;
        this.messages = messages;
        this.proposals = proposals;
        this.receipts = receipts;
        this.settings = settings;
        this.actors = actors;
        this.audit = audit;
        this.geometry = geometry;
        this.positions = positions;
        this.meterRegistry = meterRegistry;
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
    }

    // --- the driver's route --------------------------------------------------------------------

    /**
     * The route of one of the caller's visible trips. The database is read in one read-only transaction;
     * the street line is asked for after it, so a slow road provider never holds a connection.
     */
    public PortalRouteView route(CompanyScope scope, UUID tripId) {
        PortalRouteView read = readOnly.execute(status -> readRoute(scope, tripId));
        if (read == null) {
            throw new ResourceNotFoundException("Trip not found.");
        }
        List<GeoPoint> waypoints = new ArrayList<>();
        if (read.origin() != null) {
            addPoint(waypoints, read.origin().latitude(), read.origin().longitude());
        }
        read.stops().forEach(stop -> addPoint(waypoints, stop.latitude(), stop.longitude()));
        PortalRouteView.Geometry line = waypoints.size() < 2 ? null
                : geometry.roadGeometry(scope.companyId(), waypoints)
                        .map(drawn -> new PortalRouteView.Geometry("polyline" + drawn.precision(),
                                drawn.encodedPolyline(), drawn.provider()))
                        .orElse(null);
        return new PortalRouteView(read.tripId(), read.shipmentNumber(), read.status(), read.phase(),
                read.tripVersion(), read.origin(), read.stops(), read.position(), read.start(), read.legs(),
                read.distanceKm(), read.provenance(), line, read.sequenceSource(), read.sequenceChangedAt(),
                read.reorder());
    }

    private PortalRouteView readRoute(CompanyScope scope, UUID tripId) {
        portal.visibleTrip(scope, tripId);
        Trip trip = trips.findByIdAndCompanyId(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));
        RouteFrame frame = frames.frame(scope, trip, null, null);
        List<StopState> states = RouteFrameLoader.stopStates(trip);
        List<UUID> pending = EnRoutePlanner.pending(states);
        boolean onRoad = trip.status() == TripStatus.IN_TRANSIT;

        // The live estimate of each pending stop, from where the vehicle is (ADR-037's frame, ADR-011's engine).
        Map<UUID, StopSchedule> live = new HashMap<>();
        if (onRoad && !pending.isEmpty()) {
            int firstSequence = states.size() - pending.size() + 1;
            List<StopSchedule> schedule = frame.schedule(pending, firstSequence);
            for (int index = 0; index < pending.size(); index++) {
                live.put(pending.get(index), schedule.get(index));
            }
        }

        MasterReference originPlace = frames.originOf(scope, trip);
        PortalRouteView.Point origin = originPlace == null ? null
                : new PortalRouteView.Point(originPlace.name(), originPlace.latitude(), originPlace.longitude());

        List<TripStop> ordered = trip.stops().stream().sorted(Comparator.comparingInt(TripStop::sequence)).toList();
        List<PortalRouteView.RouteStop> stops = new ArrayList<>(ordered.size());
        List<PortalRouteView.Leg> legs = new ArrayList<>(ordered.size());
        GeoPoint previous = originPlace == null ? null : GeoPoint.of(originPlace.latitude(), originPlace.longitude());
        UUID previousStop = null;
        BigDecimal km = BigDecimal.ZERO;
        boolean anyEstimate = false;
        boolean anyRoad = false;
        for (TripStop stop : ordered) {
            MasterReference place = frame.place(stop.destinationId());
            StopSchedule schedule = live.get(stop.destinationId());
            PortalRouteView.Eta eta = schedule != null
                    ? (schedule.isScheduled() ? new PortalRouteView.Eta(schedule.arrivalAt(), schedule.departureAt(),
                            schedule.source(), schedule.missesWindow(),
                            PortalRouteView.EtaBasis.LIVE) : null)
                    : stop.etaArrivalAt() == null ? null
                            : new PortalRouteView.Eta(stop.etaArrivalAt(), stop.etaDepartureAt(), stop.etaSource(),
                                    stop.etaMissesWindow(), PortalRouteView.EtaBasis.PLANNED);
            stops.add(new PortalRouteView.RouteStop(stop.id(), stop.sequence(), stop.executionStatus(),
                    onRoad && stop.executionStatus() == com.ebim.tms.planning.domain.StopExecutionStatus.PENDING,
                    place == null ? null : place.code(), place == null ? null : place.name(),
                    place == null ? null : place.address(), place == null ? null : place.latitude(),
                    place == null ? null : place.longitude(), stop.serviceWindowStart(), stop.serviceWindowEnd(),
                    place == null ? null : place.contactName(), place == null ? null : place.contactPhone(),
                    stop.etaArrivalAt(), eta));

            GeoPoint here = frame.pointOf(stop.destinationId());
            TravelEstimate leg = previous == null || here == null ? null : frame.leg(previous, here);
            if (leg != null) {
                km = km.add(leg.distanceKm());
                if (leg.isEstimated()) {
                    anyEstimate = true;
                } else {
                    anyRoad = true;
                }
            }
            legs.add(new PortalRouteView.Leg(previousStop, stop.id(), leg == null ? null : leg.distanceKm(),
                    leg == null ? null : leg.travelMinutes(),
                    leg == null ? null : leg.isEstimated() ? SequenceOptimizationView.Provenance.ESTIMATE
                            : SequenceOptimizationView.Provenance.ROAD));
            if (here != null) {
                previous = here;
            }
            previousStop = stop.id();
        }

        ReportedPosition reported = positions.latestByTrip(scope.companyId(), List.of(trip.id())).get(trip.id());
        PortalRouteView.Position position = reported == null ? null
                : new PortalRouteView.Position(reported.latitude(), reported.longitude(), reported.occurredAt());
        PortalRouteView.Start start = !onRoad ? null : PortalRouteView.Start.of(frame.start());

        return new PortalRouteView(trip.id(), trip.shipmentNumber(), trip.status(),
                PortalTripSummaryView.Phase.of(trip.status()), trip.version(), origin, List.copyOf(stops), position,
                start, List.copyOf(legs), km.setScale(3, RoundingMode.HALF_UP),
                anyEstimate ? SequenceOptimizationView.Provenance.ESTIMATE
                        : anyRoad ? SequenceOptimizationView.Provenance.ROAD : SequenceOptimizationView.Provenance.NONE,
                null, SequenceOptimizationView.ChangeSource.of(trip), trip.sequenceChangedAt(),
                reorderOf(scope, trip, pending.size()));
    }

    private PortalRouteView.Reorder reorderOf(CompanyScope scope, Trip trip, int pendingCount) {
        DriverStopReorderMode mode = settings.driverStopReorder(scope.companyId());
        List<PortalRouteView.ReorderBlocker> blockers = new ArrayList<>();
        if (mode == DriverStopReorderMode.DISABLED) {
            blockers.add(PortalRouteView.ReorderBlocker.DISABLED);
        }
        if (trip.status() != TripStatus.IN_TRANSIT) {
            blockers.add(PortalRouteView.ReorderBlocker.NOT_ON_ROAD);
        } else if (pendingCount < 2) {
            blockers.add(PortalRouteView.ReorderBlocker.FEWER_THAN_TWO_PENDING);
        }
        PortalRouteView.Proposal proposal = proposals.latest(scope.companyId(), trip.id())
                .map(row -> new PortalRouteView.Proposal(row.id(), row.status(), row.stopIds(), row.createdAt(),
                        row.decidedAt(), row.decisionReason()))
                .orElse(null);
        return new PortalRouteView.Reorder(mode, blockers.isEmpty(), List.copyOf(blockers),
                mode == DriverStopReorderMode.APPROVAL, proposal);
    }

    // --- the driver: preview and save ----------------------------------------------------------

    /** What the order would do: km, minutes and windows before and after, from where the vehicle is. */
    @Transactional(readOnly = true)
    public StopSequencePreviewView preview(CompanyScope scope, UUID tripId, StopSequenceRequest request) {
        PortalTripService.requireCarrier(scope);
        portal.visibleTrip(scope, tripId);
        Trip trip = trips.findByIdAndCompanyId(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));
        DriverStopReorderMode mode = requireReorderable(scope, trip);
        List<StopState> states = RouteFrameLoader.stopStates(trip);
        List<UUID> submitted = pendingDestinations(trip, states, request.stopIds(), false);
        List<UUID> pending = EnRoutePlanner.pending(states);

        RouteFrame frame = frames.frame(scope, trip, null, null);
        int firstSequence = states.size() - pending.size() + 1;
        Plan before = frame.evaluate(pending, firstSequence);
        Plan after = frame.evaluate(submitted, firstSequence);
        Map<UUID, UUID> stopByDestination = stopByDestination(trip);

        Set<UUID> missedBefore = before.stops().stream().filter(SequenceOptimizationView.Stop::missesWindow)
                .map(SequenceOptimizationView.Stop::destinationId).collect(Collectors.toSet());
        List<UUID> newlyAtRisk = after.stops().stream()
                .filter(stop -> stop.missesWindow() && !missedBefore.contains(stop.destinationId()))
                .map(stop -> stopByDestination.get(stop.destinationId())).toList();
        return new StopSequencePreviewView(trip.id(), trip.version(), mode, mode == DriverStopReorderMode.APPROVAL,
                !submitted.equals(pending),
                PortalRouteView.Start.of(frame.start()), frame.provenance(), run(before, stopByDestination),
                run(after, stopByDestination),
                after.distanceKm().subtract(before.distanceKm()).setScale(3, RoundingMode.HALF_UP),
                after.totalMinutes() - before.totalMinutes(), newlyAtRisk);
    }

    /** What {@link #reorder} did, for the controller to answer with the route read after the commit. */
    public record ReorderOutcome(StopReorderResultView.Outcome outcome, UUID proposalId) {
    }

    /**
     * «Guardar orden» (FREE) or «Enviar propuesta» (APPROVAL). Requires {@code Idempotency-Key} (action
     * {@code STOP_REORDER}); a replay answers {@code REPLAYED} and records nothing.
     */
    @Transactional
    public ReorderOutcome reorder(CompanyScope scope, UUID tripId, String rawKey, StopSequenceRequest request) {
        PortalTripService.requireCarrier(scope);
        String key = TripMessageService.requireKey(rawKey);
        UUID actorId = actors.requireAppUserId();
        portal.visibleTrip(scope, tripId);
        Trip trip = trips.findByIdAndCompanyIdForUpdate(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));

        Optional<PortalActionReceipt> previous =
                receipts.findByCompanyIdAndAppUserIdAndIdempotencyKey(scope.companyId(), actorId, key);
        if (previous.isPresent()) {
            if (!previous.get().answersFor(PortalAction.STOP_REORDER, tripId, null, null)) {
                throw new IdempotencyConflictException(
                        "This Idempotency-Key was already used for another action. Send this one with a new key.");
            }
            return new ReorderOutcome(StopReorderResultView.Outcome.REPLAYED, null);
        }

        DriverStopReorderMode mode = requireReorderable(scope, trip);
        if (request.tripVersion() == null) {
            throw new InvalidRequestException("tripVersion is required.");
        }
        if (request.tripVersion() != trip.version()) {
            count("conflict");
            throw new ProblemTypedException(ProblemType.STOP_SEQUENCE_CHANGED, "Trip " + trip.shipmentNumber()
                    + " changed since the route was loaded. Reload it and try again.");
        }
        List<StopState> states = RouteFrameLoader.stopStates(trip);
        List<UUID> submitted = pendingDestinations(trip, states, request.stopIds(), false);
        ReorderOutcome outcome;
        if (mode == DriverStopReorderMode.FREE) {
            Map<String, Object> extras = new LinkedHashMap<>();
            extras.put("algorithm", "MANUAL");
            extras.put("by", SOURCE);
            extras.put("reorderMode", mode.name());
            OnRoadResequence done = enRoute.resequenceOnRoad(scope, trip, states, submitted, SOURCE, actorId, extras,
                    this::raced);
            proposals.supersedePending(scope.companyId(), tripId, done.at());
            messages.carrierNotice(scope, tripId, "stop-reorder:" + tripId + ":" + trip.version(),
                    carrierMessage("Reordené mis paradas pendientes.", done.before(), done.after(), done.frame().zone()));
            count("applied");
            outcome = new ReorderOutcome(StopReorderResultView.Outcome.APPLIED, null);
        } else {
            List<UUID> pending = EnRoutePlanner.pending(states);
            RouteFrame frame = frames.frame(scope, trip, null, null);
            int firstSequence = states.size() - pending.size() + 1;
            Plan before = frame.evaluate(pending, firstSequence);
            Plan after = frame.evaluate(submitted, firstSequence);
            proposals.supersedePending(scope.companyId(), tripId, frames.now());
            Map<UUID, UUID> stopByDestination = stopByDestination(trip);
            UUID proposalId = proposals.insert(new NewProposal(scope.companyId(), tripId, trip.version(),
                    submitted.stream().map(stopByDestination::get).toList(), actorId, before.distanceKm(),
                    after.distanceKm(), before.windowViolations(), after.windowViolations()));
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("change", "STOP_SEQUENCE_PROPOSED");
            metadata.put("shipmentNumber", trip.shipmentNumber());
            metadata.put("proposalId", proposalId.toString());
            metadata.put("pendingStops", submitted.size());
            metadata.put("distanceKmBefore", before.distanceKm().toPlainString());
            metadata.put("distanceKmAfter", after.distanceKm().toPlainString());
            metadata.put("windowViolationsBefore", before.windowViolations());
            metadata.put("windowViolationsAfter", after.windowViolations());
            audit.record(scope, AuditAggregateType.TRIP, tripId, AuditAction.UPDATE, metadata);
            messages.carrierNotice(scope, tripId, "stop-reorder-proposal:" + proposalId,
                    carrierMessage("Propongo un nuevo orden para mis paradas pendientes. Espera la aprobación de la"
                            + " oficina (Viaje › Orden del conductor).", before, after, frame.zone()));
            count("proposed");
            outcome = new ReorderOutcome(StopReorderResultView.Outcome.PROPOSED, proposalId);
        }

        try {
            receipts.saveAndFlush(new PortalActionReceipt(scope.companyId(), tripId, null, null,
                    PortalAction.STOP_REORDER, actorId, key));
        } catch (DataIntegrityViolationException raced) {
            throw new IdempotencyConflictException("This action is already being recorded. Retry it.");
        }
        return outcome;
    }

    // --- the office: proposals -----------------------------------------------------------------

    @Transactional(readOnly = true)
    public StopSequenceProposalsView proposals(CompanyScope scope, UUID tripId) {
        requireOffice(scope);
        Trip trip = trips.findByIdAndCompanyId(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));
        return proposalsView(scope, trip);
    }

    /** Re-validates the proposal against the trip as it is now and applies it, source DRIVER, approver recorded. */
    @Transactional
    public StopSequenceProposalsView approve(CompanyScope scope, UUID tripId, UUID proposalId,
            StopSequenceDecisionRequest request) {
        requireOffice(scope);
        UUID actorId = actors.requireAppUserId();
        Trip trip = trips.findByIdAndCompanyIdForUpdate(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));
        ProposalRow proposal = requirePending(scope, tripId, proposalId);
        if (request != null && request.version() != null && request.version() != trip.version()) {
            count("conflict");
            throw new ProblemTypedException(ProblemType.STOP_SEQUENCE_CHANGED, "Trip " + trip.shipmentNumber()
                    + " changed since it was loaded. Reload and try again.");
        }
        if (trip.status() != TripStatus.IN_TRANSIT) {
            throw new ProblemTypedException(ProblemType.STOP_REORDER_NOT_ON_ROAD, "Trip " + trip.shipmentNumber()
                    + " is " + trip.status() + ": a driver's order is applied only while the trip is on the road."
                    + " Reject the proposal instead.");
        }
        List<StopState> states = RouteFrameLoader.stopStates(trip);
        List<UUID> submitted = pendingDestinations(trip, states, proposal.stopIds(), true);
        Map<String, Object> extras = new LinkedHashMap<>();
        extras.put("algorithm", "MANUAL");
        extras.put("by", SOURCE);
        extras.put("reorderMode", DriverStopReorderMode.APPROVAL.name());
        extras.put("proposalId", proposalId.toString());
        extras.put("proposedBy", proposal.proposedBy().toString());
        OnRoadResequence done = enRoute.resequenceOnRoad(scope, trip, states, submitted, SOURCE, actorId, extras,
                this::raced);
        proposals.decide(scope.companyId(), proposalId, Status.APPROVED, actorId, done.at(), null);
        messages.officeNotice(scope, tripId, "stop-reorder-approved:" + proposalId,
                officeMessage("La oficina aprobó el orden que propusiste.", done.after(), done.frame().zone()));
        count("approved");
        return proposalsView(scope, trip);
    }

    /** Closes the proposal with a reason the driver reads in the chat. The order does not change. */
    @Transactional
    public StopSequenceProposalsView reject(CompanyScope scope, UUID tripId, UUID proposalId,
            StopSequenceDecisionRequest request) {
        requireOffice(scope);
        String reason = request == null || request.reason() == null ? null : request.reason().strip();
        if (reason == null || reason.isEmpty()) {
            throw new InvalidRequestException("reason is required to reject a proposal.");
        }
        if (reason.length() > 500) {
            throw new InvalidRequestException("reason must be at most 500 characters.");
        }
        UUID actorId = actors.requireAppUserId();
        Trip trip = trips.findByIdAndCompanyIdForUpdate(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));
        requirePending(scope, tripId, proposalId);
        proposals.decide(scope.companyId(), proposalId, Status.REJECTED, actorId, frames.now(), reason);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("change", "STOP_SEQUENCE_PROPOSAL_REJECTED");
        metadata.put("shipmentNumber", trip.shipmentNumber());
        metadata.put("proposalId", proposalId.toString());
        metadata.put("reason", reason);
        audit.record(scope, AuditAggregateType.TRIP, tripId, AuditAction.UPDATE, metadata);
        messages.officeNotice(scope, tripId, "stop-reorder-rejected:" + proposalId,
                "La oficina rechazó el orden que propusiste: " + reason + ". Sigue el orden actual de tus paradas.");
        count("rejected");
        return proposalsView(scope, trip);
    }

    // --- shared --------------------------------------------------------------------------------

    private ProposalRow requirePending(CompanyScope scope, UUID tripId, UUID proposalId) {
        ProposalRow proposal = proposals.find(scope.companyId(), tripId, proposalId)
                .orElseThrow(() -> new ResourceNotFoundException("Proposal not found on this trip."));
        if (proposal.status() != Status.PENDING) {
            throw new ProblemTypedException(ProblemType.STOP_REORDER_PROPOSAL_CLOSED,
                    "This proposal is " + proposal.status() + " and can no longer be decided.");
        }
        return proposal;
    }

    private StopSequenceProposalsView proposalsView(CompanyScope scope, Trip trip) {
        List<StopState> states = RouteFrameLoader.stopStates(trip);
        Set<UUID> pendingStops = states.stream().filter(StopState::pending).map(StopState::stopId)
                .collect(Collectors.toSet());
        Map<UUID, TripStop> stopsById = trip.stops().stream()
                .collect(Collectors.toMap(TripStop::id, Function.identity()));
        List<ProposalRow> rows = proposals.list(scope.companyId(), trip.id(), MAX_PROPOSALS);
        Map<UUID, String> names = rows.isEmpty() ? Map.of() : placeNames(scope, trip);
        int firstSequence = states.size() - pendingStops.size() + 1;
        List<StopSequenceProposalsView.ProposalView> views = rows.stream().map(row -> {
            List<StopSequenceProposalsView.ProposedStop> stops = new ArrayList<>();
            int sequence = firstSequence;
            for (UUID stopId : row.stopIds()) {
                TripStop stop = stopsById.get(stopId);
                stops.add(new StopSequenceProposalsView.ProposedStop(stopId, sequence++,
                        stop == null ? null : names.get(stop.destinationId())));
            }
            boolean applicable = row.status() == Status.PENDING && trip.status() == TripStatus.IN_TRANSIT
                    && row.stopIds().size() == pendingStops.size() && pendingStops.containsAll(row.stopIds());
            return new StopSequenceProposalsView.ProposalView(row.id(), row.status(), row.proposedByName(),
                    row.createdAt(), row.tripVersion(), List.copyOf(stops), row.distanceKmBefore(),
                    row.distanceKmAfter(), row.windowViolationsBefore(), row.windowViolationsAfter(),
                    row.decidedByName(), row.decidedAt(), row.decisionReason(), applicable);
        }).toList();
        return new StopSequenceProposalsView(trip.id(), trip.shipmentNumber(), trip.status(), trip.version(),
                SequenceOptimizationView.ChangeSource.of(trip), trip.sequenceChangedAt(), trip.sequenceBaselineKm(),
                trip.sequenceResultKm(), views);
    }

    /** The stops' place names - one lookup, no routing: the office's list needs names, not distances. */
    private Map<UUID, String> placeNames(CompanyScope scope, Trip trip) {
        Set<UUID> destinationIds = trip.stops().stream().map(TripStop::destinationId).collect(Collectors.toSet());
        Map<UUID, String> names = new HashMap<>();
        if (!destinationIds.isEmpty()) {
            destinations.findAllInCompany(destinationIds, scope.companyId())
                    .forEach((id, place) -> names.put(id, place.name()));
        }
        return names;
    }

    /** DISABLED, then not on the road: the order the app's messages are most useful in. */
    private DriverStopReorderMode requireReorderable(CompanyScope scope, Trip trip) {
        DriverStopReorderMode mode = settings.driverStopReorder(scope.companyId());
        if (mode == DriverStopReorderMode.DISABLED) {
            count("refused_disabled");
            throw new ProblemTypedException(ProblemType.STOP_REORDER_DISABLED,
                    "This company does not let drivers reorder their stops. Follow the order of trip "
                            + trip.shipmentNumber() + ", or ask the office in the chat.");
        }
        if (trip.status() != TripStatus.IN_TRANSIT) {
            throw new ProblemTypedException(ProblemType.STOP_REORDER_NOT_ON_ROAD, "Trip " + trip.shipmentNumber()
                    + " is " + trip.status() + ": the driver reorders the pending stops only while the trip is on"
                    + " the road. Before departure the order is the office's.");
        }
        return mode;
    }

    /**
     * The submitted stops as destinations, in order - checked to be exactly the trip's PENDING stops, once
     * each. A repeated id or one that is not a stop of the trip is a malformed request (400) - unless
     * {@code staleIsConflict}, for a stored proposal whose stop has since left the trip; a well-formed list
     * whose set is not today's pending set is the trip having moved on (409 {@code stop-sequence-changed}).
     */
    static List<UUID> pendingDestinations(Trip trip, List<StopState> states, List<UUID> stopIds,
            boolean staleIsConflict) {
        if (stopIds == null || stopIds.isEmpty()) {
            throw new InvalidRequestException("stopIds must list the pending stops in the new order.");
        }
        if (stopIds.stream().anyMatch(Objects::isNull) || new HashSet<>(stopIds).size() != stopIds.size()) {
            throw new InvalidRequestException("stopIds must not repeat a stop.");
        }
        Map<UUID, StopState> byStop = states.stream().collect(Collectors.toMap(StopState::stopId, Function.identity()));
        List<UUID> destinations = new ArrayList<>(stopIds.size());
        for (UUID stopId : stopIds) {
            StopState state = byStop.get(stopId);
            if (state == null) {
                if (staleIsConflict) {
                    throw changed(trip);
                }
                throw new InvalidRequestException("Stop " + stopId + " is not a stop of this trip.");
            }
            destinations.add(state.destinationId());
        }
        List<UUID> pending = EnRoutePlanner.pending(states);
        if (destinations.size() != pending.size() || !Set.copyOf(pending).containsAll(destinations)) {
            throw changed(trip);
        }
        return List.copyOf(destinations);
    }

    private static ProblemTypedException changed(Trip trip) {
        return new ProblemTypedException(ProblemType.STOP_SEQUENCE_CHANGED, "The pending stops of trip "
                + trip.shipmentNumber() + " changed since this order was made (a stop was reached or closed)."
                + " Reload the route and try again.");
    }

    private RuntimeException raced() {
        count("conflict");
        return new ProblemTypedException(ProblemType.STOP_SEQUENCE_CHANGED,
                "This trip was changed by someone else meanwhile. Reload the route and try again.");
    }

    private static void requireOffice(CompanyScope scope) {
        if (scope.isCarrierScoped()) {
            throw new AccessDeniedException("Deciding a driver's stop order is the office's.");
        }
    }

    private static Map<UUID, UUID> stopByDestination(Trip trip) {
        return trip.stops().stream().collect(Collectors.toMap(TripStop::destinationId, TripStop::id, (a, b) -> a));
    }

    private static StopSequencePreviewView.Run run(Plan plan, Map<UUID, UUID> stopByDestination) {
        List<StopSequencePreviewView.RunStop> stops = plan.stops().stream()
                .map(stop -> new StopSequencePreviewView.RunStop(stopByDestination.get(stop.destinationId()),
                        stop.sequence(), stop.name(), stop.windowStart(), stop.windowEnd(), stop.legKm(),
                        stop.legMinutes(), stop.etaArrivalAt(), stop.etaDepartureAt(), stop.missesWindow()))
                .toList();
        return new StopSequencePreviewView.Run(
                plan.destinationIds().stream().map(stopByDestination::get).toList(), plan.distanceKm(),
                plan.drivingMinutes(), plan.totalMinutes(), plan.windowViolations(), plan.unscheduledStops(), stops);
    }

    /** What the office reads in the chat when the driver reorders or proposes: the new order and the km. */
    static String carrierMessage(String headline, Plan before, Plan after, ZoneId zone) {
        StringBuilder text = new StringBuilder(headline).append(" Nuevo orden:");
        appendOrder(text, after, zone);
        text.append('\n').append(String.format(Locale.ROOT, "Recorrido pendiente: %.1f km → %.1f km",
                before.distanceKm(), after.distanceKm()));
        if (after.windowViolations() > before.windowViolations()) {
            text.append(" · ventanas en riesgo: ").append(before.windowViolations()).append(" → ")
                    .append(after.windowViolations());
        }
        return text.toString();
    }

    /** What the driver reads in the chat when the office approves. */
    static String officeMessage(String headline, Plan after, ZoneId zone) {
        StringBuilder text = new StringBuilder(headline).append(" Nuevo orden:");
        appendOrder(text, after, zone);
        return text.toString();
    }

    private static void appendOrder(StringBuilder text, Plan plan, ZoneId zone) {
        for (SequenceOptimizationView.Stop stop : plan.stops()) {
            text.append('\n').append(stop.sequence()).append(". ")
                    .append(stop.name() == null ? (stop.code() == null ? "Parada" : stop.code()) : stop.name());
            if (stop.etaArrivalAt() != null) {
                text.append(" · llegada aprox. ").append(stop.etaArrivalAt().atZoneSameInstant(zone).format(HOUR));
            }
        }
    }

    private static void addPoint(List<GeoPoint> points, BigDecimal latitude, BigDecimal longitude) {
        GeoPoint point = GeoPoint.of(latitude, longitude);
        if (point != null) {
            points.add(point);
        }
    }

    private void count(String outcome) {
        Counter.builder(REORDER_METRIC).tag("outcome", outcome).register(meterRegistry).increment();
    }
}
