package com.ebim.tms.intelligence.application.delayrisk;

import com.ebim.tms.intelligence.application.delayrisk.DelayRiskPredictor.Prediction;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskViews.BacktestView;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskViews.FitView;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskViews.ModelInfo;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskViews.StopRisk;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskViews.TripRisk;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskViews.TripsView;
import com.ebim.tms.intelligence.application.port.DelayRiskModelStore;
import com.ebim.tms.intelligence.domain.delayrisk.DelayRiskCalibration;
import com.ebim.tms.intelligence.domain.delayrisk.DelayRiskModel;
import com.ebim.tms.intelligence.domain.delayrisk.RiskProvenance;
import com.ebim.tms.planning.application.LiveFleetService;
import com.ebim.tms.planning.application.LiveFleetView;
import com.ebim.tms.planning.application.StopPunctualityService;
import com.ebim.tms.planning.application.StopPunctualityService.PunctualityStop;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IA-8: predictive delay risk learned from the company's own history (ADR-036).
 *
 * <ul>
 *   <li>{@link #trips} - every trip of the day still ahead, and every trip on the road, scored stop by
 *       stop on read from the stored model (or the rule);</li>
 *   <li>{@link #fit} - refit the company's model from its served stops, now;</li>
 *   <li>{@link #backtest} - fit on the days before a period and score the period, to show how the
 *       predictions compare with what happened.</li>
 * </ul>
 *
 * <p><b>Informative only.</b> A prediction is read by a person; it writes no status, no ETA, no
 * alert and no customer notification (ADR-007's spirit, ADR-032). The only write here is the
 * company's own model row.
 */
@Service
public class DelayRiskService {

    private static final Logger log = LoggerFactory.getLogger(DelayRiskService.class);

    /** Backtest periods are bounded so one request cannot read a year twice. */
    static final long MAX_BACKTEST_DAYS = 92;
    /** Stops read per request: plenty for {@code maxTrips} trips of any real length. */
    static final int STOPS_PER_TRIP = 60;

    private final StopPunctualityService punctuality;
    private final LiveFleetService liveFleet;
    private final DelayRiskModelStore store;
    private final DelayRiskProperties properties;
    private final AuditRecorder auditRecorder;
    private final AuditActorProvider actorProvider;
    private final Clock clock;

    public DelayRiskService(StopPunctualityService punctuality, LiveFleetService liveFleet, DelayRiskModelStore store,
            DelayRiskProperties properties, AuditRecorder auditRecorder, AuditActorProvider actorProvider,
            Clock clock) {
        this.punctuality = punctuality;
        this.liveFleet = liveFleet;
        this.store = store;
        this.properties = properties;
        this.auditRecorder = auditRecorder;
        this.actorProvider = actorProvider;
        this.clock = clock;
    }

    // --- prediction ------------------------------------------------------------------------

    /** The trips of {@code date} (today when null) still ahead, and every trip on the road when it is today. */
    public TripsView trips(CompanyScope scope, LocalDate date) {
        return trips(scope, date, null, true);
    }

    /**
     * {@link #trips(CompanyScope, LocalDate)} narrowed for the screens that poll it (workstream E2).
     *
     * <p>The full answer carries every stop of every trip - at 300 trips of 30 stops that is about
     * 5 MB of JSON, polled by the live map, which draws one badge per trip. {@code includeStops =
     * false} keeps every trip-level figure (probability, band, worst stop, factors, running delay)
     * and leaves each {@code stops} list empty; {@code tripId} keeps that one trip only, which is all
     * the trip workspace reads. Neither changes how anything is scored.
     */
    public TripsView trips(CompanyScope scope, LocalDate date, UUID tripId, boolean includeStops) {
        LocalDate day = date != null ? date : scope.today();
        OffsetDateTime now = OffsetDateTime.now(clock);
        DelayRiskModel model = store.load(scope.companyId()).orElse(null);
        DelayRiskPredictor.Settings settings = properties.settings();

        List<PunctualityStop> stops = punctuality.openStops(scope, day, day.equals(scope.today()),
                properties.maxTrips() * STOPS_PER_TRIP);
        Map<UUID, List<PunctualityStop>> byTrip = new LinkedHashMap<>();
        for (PunctualityStop stop : stops) {
            if (tripId == null || tripId.equals(stop.tripId())) {
                byTrip.computeIfAbsent(stop.tripId(), id -> new ArrayList<>()).add(stop);
            }
        }
        Map<UUID, LiveEta> live = byTrip.isEmpty() ? Map.of() : liveEtas(scope);

        List<TripRisk> trips = new ArrayList<>();
        for (List<PunctualityStop> tripStops : byTrip.values()) {
            if (trips.size() >= properties.maxTrips()) {
                break;
            }
            TripRisk scored = scoreTrip(tripStops, model, settings, live.get(tripStops.get(0).tripId()), now);
            trips.add(includeStops ? scored : scored.withoutStops());
        }
        trips.sort(Comparator.comparing((TripRisk trip) -> trip.probability() == null ? -1 : trip.probability())
                .reversed()
                .thenComparing(TripRisk::shipmentNumber, Comparator.nullsLast(Comparator.naturalOrder())));
        return new TripsView(day, now, modelInfo(model, settings), trips);
    }

    /** A trip's stops scored in sequence; the projection carries what each upstream stop adds. */
    TripRisk scoreTrip(List<PunctualityStop> stops, DelayRiskModel model, DelayRiskPredictor.Settings settings,
            LiveEta live, OffsetDateTime now) {
        List<PunctualityStop> ordered = stops.stream().sorted(Comparator.comparingInt(PunctualityStop::sequence))
                .toList();
        PunctualityStop first = ordered.get(0);
        boolean usable = DelayRiskPredictor.usable(model, settings);
        Long liveDelay = live == null ? null : ordered.stream()
                .filter(stop -> stop.stopId().equals(live.stopId()) && stop.etaArrivalAt() != null)
                .findFirst()
                .map(stop -> Duration.between(stop.etaArrivalAt(), live.etaAt()).toMinutes())
                .orElse(null);
        Long runningDelay = liveDelay != null ? liveDelay : runningDelay(ordered, now);

        List<StopRisk> views = new ArrayList<>(ordered.size());
        double extraMinutes = runningDelay == null ? 0 : Math.max(0, runningDelay);
        boolean firstPending = true;
        StopRisk worst = null;
        for (PunctualityStop stop : ordered) {
            if (!"PENDING".equals(stop.executionStatus())) {
                views.add(unscored(stop, null));
                continue;
            }
            DelayRiskModel.SegmentStats destination = usable && stop.destinationId() != null
                    ? model.destinations().get(stop.destinationId().toString()) : null;
            // The live estimate already covers the leg into the next stop; later legs take history's pace.
            if (!(firstPending && liveDelay != null)) {
                extraMinutes += slowLegMinutes(stop, destination);
            }
            firstPending = false;
            OffsetDateTime projected = stop.etaArrivalAt() == null ? null
                    : stop.etaArrivalAt().plusSeconds(Math.round(extraMinutes * 60));
            if (stop.windowEndAt() == null) {
                views.add(unscored(stop, projected));
            } else {
                long projectedLate = projected == null ? 0
                        : Math.max(0, Duration.between(stop.windowEndAt(), projected).toMinutes());
                StopFeatures features = StopFeatures.of(stop, runningDelay, stop.incidents(), destination);
                Prediction prediction = DelayRiskPredictor.predict(model, features, projectedLate, stop.carrierKey(),
                        settings);
                StopRisk view = new StopRisk(stop.stopId(), stop.sequence(), stop.destinationId(),
                        stop.destinationCode(), stop.destinationName(), stop.executionStatus(), stop.windowStart(),
                        stop.windowEnd(), stop.etaArrivalAt(), projected, prediction.probability(),
                        prediction.band(), prediction.expectedDelayMinutes(), prediction.provenance(), prediction.sampleSize(),
                        prediction.factors());
                views.add(view);
                if (worst == null || view.probability() > worst.probability()) {
                    worst = view;
                }
            }
            extraMinutes += longServiceMinutes(stop, destination);
        }
        return new TripRisk(first.tripId(), first.shipmentNumber(), first.tripStatus(), first.carrierName(),
                worst == null ? null : worst.probability(), worst == null ? null : worst.band(),
                worst == null ? null : worst.expectedDelayMinutes(), worst == null ? null : worst.provenance(),
                worst == null ? null : worst.sampleSize(), worst == null ? null : worst.stopId(), worst == null ? null : worst.sequence(),
                worst == null ? null : worst.destinationName(), worst == null ? List.of() : worst.factors(),
                runningDelay, liveDelay != null, views);
    }

    /**
     * How late the trip runs against its plan now: the latest stop it left (against its stamped
     * departure), else the stop it is at (against its stamped arrival), else its departure from the
     * origin, else - not yet gone - how far past its planned departure the clock already is.
     */
    static Long runningDelay(List<PunctualityStop> ordered, OffsetDateTime now) {
        for (int i = ordered.size() - 1; i >= 0; i--) {
            PunctualityStop stop = ordered.get(i);
            if (stop.actualDepartureAt() != null && stop.etaDepartureAt() != null) {
                return Duration.between(stop.etaDepartureAt(), stop.actualDepartureAt()).toMinutes();
            }
            if (stop.actualArrivalAt() != null && stop.etaArrivalAt() != null && stop.actualDepartureAt() == null) {
                return Duration.between(stop.etaArrivalAt(), stop.actualArrivalAt()).toMinutes();
            }
        }
        PunctualityStop first = ordered.get(0);
        if (first.tripActualDepartureAt() != null && first.tripPlannedDepartureAt() != null) {
            return Duration.between(first.tripPlannedDepartureAt(), first.tripActualDepartureAt()).toMinutes();
        }
        if (first.tripActualDepartureAt() == null && first.tripPlannedDepartureAt() != null) {
            return Math.max(0, Duration.between(first.tripPlannedDepartureAt(), now).toMinutes());
        }
        return null;
    }

    /** Planned leg minutes times how much slower than planned history says legs into this place run. */
    static double slowLegMinutes(PunctualityStop stop, DelayRiskModel.SegmentStats destination) {
        if (destination == null || destination.legs() < StopFeatures.MIN_LEGS_FOR_RATIO
                || stop.etaArrivalAt() == null || stop.previousPlannedDepartureAt() == null) {
            return 0;
        }
        double planned = Duration.between(stop.previousPlannedDepartureAt(), stop.etaArrivalAt()).toSeconds() / 60.0;
        return planned <= 0 ? 0 : planned * Math.max(0, destination.legRatio() - 1);
    }

    /** How much longer than planned a stop's service typically runs here (never negative). */
    static double longServiceMinutes(PunctualityStop stop, DelayRiskModel.SegmentStats destination) {
        if (destination == null || destination.services() < StopFeatures.MIN_LEGS_FOR_RATIO
                || stop.etaArrivalAt() == null || stop.etaDepartureAt() == null) {
            return 0;
        }
        double planned = Duration.between(stop.etaArrivalAt(), stop.etaDepartureAt()).toSeconds() / 60.0;
        return Math.max(0, destination.serviceMinutes() - planned);
    }

    private static StopRisk unscored(PunctualityStop stop, OffsetDateTime projected) {
        return new StopRisk(stop.stopId(), stop.sequence(), stop.destinationId(), stop.destinationCode(),
                stop.destinationName(), stop.executionStatus(), stop.windowStart(), stop.windowEnd(), stop.etaArrivalAt(), projected, null,
                null, null, null, null, List.of());
    }

    /** The next stop's live estimate per trip on the road (ADR-033), when the caller may see the map. */
    private Map<UUID, LiveEta> liveEtas(CompanyScope scope) {
        if (!scope.has(Permission.MONITORING_TRANSPORT_READ)) {
            return Map.of();
        }
        try {
            Map<UUID, LiveEta> result = new HashMap<>();
            for (LiveFleetView.Vehicle vehicle : liveFleet.fleet(scope).vehicles()) {
                LiveFleetView.NextStop next = vehicle.nextStop();
                if (next != null && next.etaAt() != null && next.etaBasis() == LiveFleetView.EtaBasis.LIVE_POSITION) {
                    result.put(vehicle.tripId(), new LiveEta(next.stopId(), next.etaAt()));
                }
            }
            return result;
        } catch (RuntimeException failed) {
            // Without the live map the plan's running delay still answers.
            log.warn("Delay risk could not read the live fleet: {}", failed.getClass().getSimpleName());
            return Map.of();
        }
    }

    record LiveEta(UUID stopId, OffsetDateTime etaAt) {
    }

    private ModelInfo modelInfo(DelayRiskModel model, DelayRiskPredictor.Settings settings) {
        if (model == null) {
            return new ModelInfo(RiskProvenance.RULE, 0, 0, null, null, null, null, settings.minSamples());
        }
        return new ModelInfo(DelayRiskPredictor.usable(model, settings) ? RiskProvenance.HISTORY : RiskProvenance.RULE,
                model.sampleSize(), model.lateCount(), model.sampleSize() == 0 ? null : round(model.baseRate()),
                model.fittedAt(), model.windowFrom(), model.windowTo(), settings.minSamples());
    }

    // --- fitting ---------------------------------------------------------------------------

    /**
     * Refits the company's model from the served stops of the last {@code lookbackDays} and stores it.
     * Runs for a person (the endpoint) or for the scheduled job (SystemJobAuthentication).
     */
    @Transactional
    public FitView fit(CompanyScope scope) {
        LocalDate to = scope.today();
        LocalDate from = to.minusDays(properties.fit().lookbackDays() - 1L);
        OffsetDateTime now = OffsetDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        List<PunctualityStop> served = punctuality.servedStops(scope, from, to, properties.fit().maxObservations());
        DelayRiskModel model = DelayRiskFitter.fit(served, properties.priorStrength(), now, from, to);
        store.save(scope.companyId(), model, actorProvider.writerAppUserId());

        Map<String, Object> changes = new LinkedHashMap<>();
        changes.put("delayRiskModelFitted", true);
        changes.put("sampleSize", model.sampleSize());
        changes.put("windowFrom", from.toString());
        changes.put("windowTo", to.toString());
        auditRecorder.record(scope, AuditAggregateType.COMPANY, scope.companyId(), AuditAction.UPDATE, changes);

        DelayRiskPredictor.Settings settings = properties.settings();
        return new FitView(model.fittedAt(), from, to, model.sampleSize(), model.lateCount(),
                model.sampleSize() == 0 ? null : round(model.baseRate()), model.lambda(), model.offset(),
                (int) model.destinations().values().stream().filter(stats -> stats.legs() > 0).count(),
                DelayRiskPredictor.usable(model, settings) ? RiskProvenance.HISTORY : RiskProvenance.RULE,
                settings.minSamples());
    }

    // --- backtest --------------------------------------------------------------------------

    /**
     * Fits on the {@code lookbackDays} before {@code from} - never on the period itself - and scores
     * every stop served between {@code from} and {@code to} as it stood when the vehicle left the
     * previous stop. Writes nothing.
     */
    public BacktestView backtest(CompanyScope scope, LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            throw new InvalidRequestException("'from' and 'to' are required and 'from' must not be after 'to'.");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_BACKTEST_DAYS) {
            throw new InvalidRequestException("A backtest covers at most " + MAX_BACKTEST_DAYS + " days.");
        }
        LocalDate trainTo = from.minusDays(1);
        LocalDate trainFrom = trainTo.minusDays(properties.fit().lookbackDays() - 1L);
        DelayRiskModel model = DelayRiskFitter.fit(
                punctuality.servedStops(scope, trainFrom, trainTo, properties.fit().maxObservations()),
                properties.priorStrength(), OffsetDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS), trainFrom,
                trainTo);
        DelayRiskPredictor.Settings settings = properties.settings();
        boolean usable = DelayRiskPredictor.usable(model, settings);

        List<DelayRiskCalibration.Scored> scored = new ArrayList<>();
        for (PunctualityStop stop : punctuality.servedStops(scope, from, to, properties.fit().maxObservations())) {
            if (stop.actualArrivalAt() == null || stop.windowEndAt() == null) {
                continue;
            }
            DelayRiskModel.SegmentStats destination = usable && stop.destinationId() != null
                    ? model.destinations().get(stop.destinationId().toString()) : null;
            StopFeatures features = StopFeatures.ofServed(stop, destination);
            scored.add(new DelayRiskCalibration.Scored(DelayRiskPredictor.probability(model, features, settings),
                    stop.actualArrivalAt().isAfter(stop.windowEndAt())));
        }
        return new BacktestView(from, to, trainFrom, trainTo, model.sampleSize(),
                usable ? RiskProvenance.HISTORY : RiskProvenance.RULE,
                DelayRiskCalibration.of(scored, settings.mediumFrom(), settings.highFrom()));
    }

    private static double round(double value) {
        return Math.round(value * 1000) / 1000.0;
    }
}
