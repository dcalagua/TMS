package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.EnRoutePlanner.Proposal;
import com.ebim.tms.planning.application.EnRoutePlanner.StopState;
import com.ebim.tms.planning.application.SequenceOptimizationView.LastChange;
import com.ebim.tms.planning.application.SequenceOptimizationView.Place;
import com.ebim.tms.planning.application.SequenceOptimizationView.Plan;
import com.ebim.tms.planning.application.optimization.RouteOptimizationProperties;
import com.ebim.tms.planning.application.optimization.RouteSequenceOptimizer;
import com.ebim.tms.planning.domain.StopSchedule;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.planning.domain.TripStop;
import com.ebim.tms.planning.infrastructure.TripRepository;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.security.CompanyScope;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Re-optimises the remaining stops of a trip on the road (ADR-037, amending ADR-034 section 5).
 *
 * <h2>What moves and what does not</h2>
 *
 * <p>Only {@code PENDING} stops are reordered. Stops already resolved, and the one the vehicle is at,
 * keep their place at the front. The route is measured from where the vehicle is now
 * ({@link VehicleStart}: the stop it is at, its last fresh position, the last stop it resolved, the
 * origin), with the same port and the same ETA engine ADR-034 uses.
 *
 * <h2>A person decides; a position never does</h2>
 *
 * <p>{@link #propose} writes nothing. {@link #apply} is the office applying a decision with the trip
 * version it saw. Nothing here runs by itself and no position reorders anything (ADR-007, ADR-033):
 * the position only says where the measuring starts.
 *
 * <h2>Who is told</h2>
 *
 * <ul>
 *   <li><b>The driver</b>: a message in the trip chat (V82) from the person who applied it, with the new
 *       order, and the portal's banner (the trip's {@code sequenceChangedAt} is after its departure).</li>
 *   <li><b>The customers</b> of the stops whose ETA moved: the ETA-moved notice of ADR-032, through
 *       {@link CustomerNoticeTrigger#etaRecomputed}, exactly as a recomputation on the road does.</li>
 *   <li><b>The warehouse is not.</b> The contract's {@code TRANSPORT_PLAN_UPDATED} is defined before
 *       departure, and a WMS ignores every plan event once the load is {@code SHIPPED}
 *       (WAREHOUSE_EXECUTION_V1 section 3.3). Sending one would be noise the contract tells it to drop.</li>
 * </ul>
 */
@Service
public class EnRouteOptimizationService {

    static final String OPTIMIZATION_METRIC = "tms.planning.en_route.optimizations";

    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm");

    private final TripRepository tripRepository;
    private final RouteFrameLoader frames;
    private final RouteSequenceOptimizer optimizer;
    private final RouteOptimizationProperties optimizationProperties;
    private final TripService tripService;
    private final TripMessageService messages;
    private final AuditActorProvider auditActorProvider;
    private final AuditRecorder auditRecorder;
    private final ObjectProvider<CustomerNoticeTrigger> customerNotices;
    private final MeterRegistry meterRegistry;

    @SuppressWarnings("java:S107")
    public EnRouteOptimizationService(TripRepository tripRepository, RouteFrameLoader frames,
            RouteSequenceOptimizer optimizer, RouteOptimizationProperties optimizationProperties,
            TripService tripService, TripMessageService messages, AuditActorProvider auditActorProvider,
            AuditRecorder auditRecorder, ObjectProvider<CustomerNoticeTrigger> customerNotices,
            MeterRegistry meterRegistry) {
        this.tripRepository = tripRepository;
        this.frames = frames;
        this.optimizer = optimizer;
        this.optimizationProperties = optimizationProperties;
        this.tripService = tripService;
        this.messages = messages;
        this.auditActorProvider = auditActorProvider;
        this.auditRecorder = auditRecorder;
        this.customerNotices = customerNotices;
        this.meterRegistry = meterRegistry;
    }

    /** The optimiser's best order for the pending stops, from where the vehicle is. Writes nothing. */
    @Transactional(readOnly = true)
    public EnRouteOptimizationView propose(CompanyScope scope, UUID tripId) {
        Trip trip = tripRepository.findByIdAndCompanyId(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip " + tripId + " was not found."));
        RouteFrame frame = frames.frame(scope, trip, null, null);
        List<StopState> stops = RouteFrameLoader.stopStates(trip);
        Proposal proposal = EnRoutePlanner.propose(frame, stops, optimizer, optimizationProperties.settings());
        count(proposal.improved() ? "proposed_improved" : "proposed_unchanged");
        return view(trip, frame, proposal);
    }

    /**
     * Writes the new order of the pending stops, re-stamps their ETAs from where the vehicle is, tells
     * the driver and the customers whose ETA moved, and audits it.
     */
    @Transactional
    public TripDetailView apply(CompanyScope scope, UUID tripId, EnRouteApplyRequest request) {
        Trip trip = tripRepository.findByIdAndCompanyIdForUpdate(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip " + tripId + " was not found."));
        if (trip.status() != TripStatus.IN_TRANSIT) {
            throw new ConflictException("Shipment " + trip.shipmentNumber() + " is " + trip.status()
                    + ": re-optimising on the road applies to a trip in transit. Before departure, use the"
                    + " sequence optimisation.");
        }
        if (request.version() != trip.version()) {
            count("conflict");
            throw new ConflictException("This trip was changed by someone else since it was loaded. Reload and try again.");
        }
        List<StopState> stops = RouteFrameLoader.stopStates(trip);
        List<UUID> pending = EnRoutePlanner.pending(stops);
        List<UUID> submitted = request.pendingDestinationIds();
        if (submitted.size() != new HashSet<>(submitted).size()) {
            throw new InvalidRequestException("pendingDestinationIds must not repeat a destination.");
        }
        if (submitted.size() != pending.size() || !Set.copyOf(pending).containsAll(submitted)) {
            count("conflict");
            throw new ConflictException("The pending stops of shipment " + trip.shipmentNumber()
                    + " changed since the proposal was made (a stop was reached or closed). Reload and try again.");
        }
        UUID actorId = auditActorProvider.requireAppUserId();
        String source = request.sourceOrDefault();

        OnRoadResequence done = resequenceOnRoad(scope, trip, stops, submitted, source, actorId,
                Map.of("algorithm", "MANUAL".equals(source) ? "MANUAL" : optimizer.algorithm()), () -> {
                    count("conflict");
                    return new ConflictException(
                            "This trip was changed by someone else since it was loaded. Reload and try again.");
                });
        messages.officeNotice(scope, trip.id(), "en-route-sequence:" + trip.id() + ":" + trip.version(),
                driverMessage(done.after(), done.frame().zone()));
        count("applied");
        return tripService.get(scope, trip.id());
    }

    /** What an on-road resequence wrote: the frame it was measured in, the run before and after, and when. */
    record OnRoadResequence(RouteFrame frame, Plan before, Plan after, int firstSequence, OffsetDateTime at) {
    }

    /**
     * The one write path for a new order of the pending stops of a trip on the road - the office's
     * (ADR-037) and the driver's (ADR-045, source {@code DRIVER}). The caller has locked the trip, checked
     * its status and version, and that {@code submitted} is exactly the pending set.
     *
     * <p>Writes the order (V78 columns), re-stamps the pending stops' ETAs from where the vehicle is, audits
     * {@code TRIP}/{@code UPDATE} with {@code change=STOP_SEQUENCE}, {@code phase=EN_ROUTE} and the figures
     * before and after (plus {@code auditExtras}), and hands the re-stamped schedule to the ETA-moved
     * customer notice (ADR-032). Telling the other side - the chat - is the caller's.
     *
     * @param raced what to throw when the optimistic lock loses a race at flush
     */
    @SuppressWarnings("java:S107")
    OnRoadResequence resequenceOnRoad(CompanyScope scope, Trip trip, List<StopState> stops, List<UUID> submitted,
            String source, UUID actorId, Map<String, Object> auditExtras,
            java.util.function.Supplier<RuntimeException> raced) {
        List<UUID> pending = EnRoutePlanner.pending(stops);
        RouteFrame frame = frames.frame(scope, trip, null, null);
        int firstSequence = stops.size() - pending.size() + 1;
        Plan before = frame.evaluate(pending, firstSequence);
        Plan after = frame.evaluate(submitted, firstSequence);
        OffsetDateTime now = frames.now();

        trip.resequence(EnRoutePlanner.compose(stops, submitted), source, before.distanceKm(), after.distanceKm(),
                now, actorId);
        restamp(trip, frame, submitted, firstSequence, now);
        try {
            tripRepository.saveAndFlush(trip);
        } catch (ObjectOptimisticLockingFailureException lost) {
            throw raced.get();
        }

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("change", "STOP_SEQUENCE");
        metadata.put("phase", "EN_ROUTE");
        metadata.put("shipmentNumber", trip.shipmentNumber());
        metadata.put("source", source);
        metadata.putAll(auditExtras);
        metadata.put("start", frame.start().source().name());
        metadata.put("provenance", frame.provenance());
        metadata.put("pendingStops", submitted.size());
        metadata.put("distanceKmBefore", before.distanceKm().toPlainString());
        metadata.put("distanceKmAfter", after.distanceKm().toPlainString());
        metadata.put("windowViolationsBefore", before.windowViolations());
        metadata.put("windowViolationsAfter", after.windowViolations());
        auditRecorder.record(scope, AuditAggregateType.TRIP, trip.id(), AuditAction.UPDATE, metadata);

        CustomerNoticeTrigger notices = customerNotices.getIfAvailable();
        if (notices != null) {
            notices.etaRecomputed(scope, trip, frame.schedule(submitted, firstSequence), now);
        }
        return new OnRoadResequence(frame, before, after, firstSequence, now);
    }

    /**
     * Writes the pending stops' new ETAs, computed from where the vehicle is - not from the planned
     * departure, which is hours behind a trip on the road. Resolved stops keep what they had.
     */
    static void restamp(Trip trip, RouteFrame frame, List<UUID> pendingOrder, int firstSequence,
            OffsetDateTime calculatedAt) {
        Map<UUID, TripStop> byDestination = trip.stops().stream()
                .collect(Collectors.toMap(TripStop::destinationId, Function.identity(), (a, b) -> a));
        List<StopSchedule> schedules = frame.schedule(pendingOrder, firstSequence);
        for (int index = 0; index < pendingOrder.size(); index++) {
            TripStop stop = byDestination.get(pendingOrder.get(index));
            if (stop != null) {
                stop.applySchedule(schedules.get(index), calculatedAt);
            }
        }
    }

    /** What the driver reads in the chat: the new order of what is left, with the estimated arrivals. */
    static String driverMessage(Plan after, ZoneId zone) {
        StringBuilder text = new StringBuilder("La oficina reordenó tus paradas pendientes. Nuevo orden:");
        for (SequenceOptimizationView.Stop stop : after.stops()) {
            text.append('\n').append(stop.sequence()).append(". ")
                    .append(stop.name() == null ? (stop.code() == null ? "Parada" : stop.code()) : stop.name());
            if (stop.etaArrivalAt() != null) {
                text.append(" · llegada aprox. ").append(stop.etaArrivalAt().atZoneSameInstant(zone).format(HOUR));
            }
        }
        return text.toString();
    }

    private EnRouteOptimizationView view(Trip trip, RouteFrame frame, Proposal proposal) {
        Plan current = proposal.current();
        Plan proposed = proposal.proposed();
        boolean onRoad = trip.status() == TripStatus.IN_TRANSIT;
        boolean applicable = onRoad && proposal.currentPending().size() >= 2;
        String reason = applicable ? null
                : !onRoad ? "The shipment is " + trip.status() + ": re-optimising on the road needs a trip in transit."
                        : "Fewer than two stops are still pending: there is nothing to reorder.";
        BigDecimal savingsKm = current.distanceKm().subtract(proposed.distanceKm()).setScale(3, RoundingMode.HALF_UP);
        BigDecimal savingsPercent = current.distanceKm().signum() == 0 ? BigDecimal.ZERO
                : savingsKm.multiply(BigDecimal.valueOf(100)).divide(current.distanceKm(), 1, RoundingMode.HALF_UP);
        VehicleStart start = frame.start();
        Place origin = new Place(null, start.source().name(), start.label(), start.latitude(), start.longitude());
        LastChange last = trip.sequenceSource() == null ? null
                : new LastChange(trip.sequenceSource(), trip.sequenceChangedAt(), trip.sequenceBaselineKm(),
                        trip.sequenceResultKm());
        SequenceOptimizationView comparison = new SequenceOptimizationView(trip.id(), trip.shipmentNumber(),
                trip.version(), trip.status().name(), applicable, reason, optimizer.algorithm(), frame.provenance(),
                null, start.at(), false, origin, current, proposed, savingsKm, savingsPercent,
                current.totalMinutes() - proposed.totalMinutes(), proposal.improved(), proposal.unlocated(), last);
        List<EnRouteOptimizationView.FixedStop> fixed = proposal.fixed().stream().map(stop -> {
            MasterReference place = frame.place(stop.destinationId());
            return new EnRouteOptimizationView.FixedStop(stop.sequence(), stop.destinationId(),
                    place == null ? null : place.code(), place == null ? null : place.name(), stop.status().name());
        }).toList();
        return new EnRouteOptimizationView(comparison, EnRouteOptimizationView.Start.of(start), fixed,
                proposal.currentPending(), current.windowViolations(), proposed.windowViolations());
    }

    private void count(String outcome) {
        Counter.builder(OPTIMIZATION_METRIC).tag("outcome", outcome).register(meterRegistry).increment();
    }
}
