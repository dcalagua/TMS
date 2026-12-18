package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.port.LiveFleetQueriesPort;
import com.ebim.tms.planning.application.port.LiveFleetQueriesPort.OnRoadTrip;
import com.ebim.tms.planning.application.port.LiveFleetQueriesPort.StopRow;
import com.ebim.tms.planning.application.port.PlanningRunStorePort;
import com.ebim.tms.planning.domain.PlanningRun;
import com.ebim.tms.planning.domain.SimulatedRoute;
import com.ebim.tms.shared.reference.DestinationLookupPort;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OriginLookupPort;
import com.ebim.tms.shared.reference.TrackingIntakeOutcome;
import com.ebim.tms.shared.reference.TrackingIntakePort;
import com.ebim.tms.shared.reference.TrackingIntakeResult;
import com.ebim.tms.shared.reference.TrackingReport;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.CompanyScopeLoader;
import com.ebim.tms.shared.security.SystemJobAuthentication;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Moving dots for a demo (ADR-033 section 6): for every trip on the road, a position interpolated
 * along its stop sequence ({@link SimulatedRoute}), written through the same intake as a real
 * feed with the provider {@value #PROVIDER} - so the live map, its staleness and its ETA behave
 * exactly as they would with a phone or a telematics box.
 *
 * <p><b>Fenced so it never runs by accident.</b> The bean exists only under the Spring profile
 * {@code demo} <em>and</em> with {@code tms.demo.position-simulator.enabled=true}; production sets
 * neither. Every point it writes is labelled {@value #PROVIDER} on the map and in the table, so a
 * simulated position can never be mistaken for a reported one.
 *
 * <p>It moves no lifecycle, exactly like a real feed: the vehicle waits just short of its next stop
 * until somebody presses "Llegué" (ADR-007).
 */
@Service
@Profile("demo")
@ConditionalOnProperty(prefix = "tms.demo.position-simulator", name = "enabled", havingValue = "true")
public class DemoPositionSimulator {

    public static final String PROVIDER = "demo-simulator";
    public static final String ACTOR_LABEL = "system:demo-position-simulator";

    private static final Logger log = LoggerFactory.getLogger(DemoPositionSimulator.class);

    private final LiveFleetQueriesPort queries;
    private final PlanningRunStorePort planningRuns;
    private final OriginLookupPort origins;
    private final DestinationLookupPort destinations;
    private final TrackingIntakePort intake;
    private final CompanyScopeLoader companyScopeLoader;
    private final TransactionTemplate transactionTemplate;
    private final DemoPositionSimulatorProperties properties;
    private final Clock clock;

    @SuppressWarnings("java:S107")
    public DemoPositionSimulator(LiveFleetQueriesPort queries, PlanningRunStorePort planningRuns,
            OriginLookupPort origins, DestinationLookupPort destinations, TrackingIntakePort intake,
            CompanyScopeLoader companyScopeLoader, PlatformTransactionManager transactionManager,
            DemoPositionSimulatorProperties properties, Clock clock) {
        this.queries = queries;
        this.planningRuns = planningRuns;
        this.origins = origins;
        this.destinations = destinations;
        this.intake = intake;
        this.companyScopeLoader = companyScopeLoader;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.properties = properties;
        this.clock = clock;
        log.warn("DEMO position simulator is ON: every {}s, trips on the road get a simulated position at {} km/h "
                        + "(x{}), labelled '{}'. Never enable this in production.",
                properties.interval().toSeconds(), properties.speedKph(), properties.speedMultiplier(), PROVIDER);
    }

    /** One pass over every company with a trip on the road. Returns how many points were stored. */
    public int simulateAll() {
        int recorded = 0;
        for (UUID companyId : queries.companiesWithTripsOnRoad()) {
            Optional<CompanyScope> scope = companyScopeLoader.loadActiveCompanyScope(companyId);
            if (scope.isEmpty()) {
                continue;
            }
            try {
                Integer stored = SystemJobAuthentication.runAs(scope.get(), ACTOR_LABEL,
                        () -> transactionTemplate.execute(status -> simulateCompany(scope.get())));
                recorded += stored == null ? 0 : stored;
            } catch (RuntimeException failure) {
                log.warn("The demo position simulator failed for company {}; the next pass retries", companyId,
                        failure);
            }
        }
        return recorded;
    }

    int simulateCompany(CompanyScope scope) {
        UUID companyId = scope.companyId();
        OffsetDateTime now = OffsetDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        List<OnRoadTrip> trips = queries.onRoad(companyId, 2000);
        if (trips.isEmpty()) {
            return 0;
        }
        Map<UUID, List<StopRow>> stopsByTrip = queries.stopsOf(companyId,
                        trips.stream().map(OnRoadTrip::tripId).toList()).stream()
                .collect(Collectors.groupingBy(StopRow::tripId));
        Set<UUID> destinationIds = stopsByTrip.values().stream().flatMap(List::stream).map(StopRow::destinationId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, MasterReference> places = destinationIds.isEmpty() ? Map.of()
                : destinations.findAllInCompany(destinationIds, companyId);
        Map<UUID, MasterReference> originByRun = originsByRun(companyId, trips);

        List<TrackingReport> reports = new ArrayList<>();
        for (OnRoadTrip trip : trips) {
            List<SimulatedRoute.Waypoint> route = route(trip, originByRun.get(trip.planningRunId()),
                    stopsByTrip.getOrDefault(trip.tripId(), List.of()), places, now);
            SimulatedRoute.positionAt(route, now, properties.effectiveSpeedKph()).ifPresent(fix -> reports.add(
                    new TrackingReport(trip.shipmentNumber(), PROVIDER, now, fix.latitude(), fix.longitude(),
                            fix.speedKph().signum() == 0 ? BigDecimal.ZERO
                                    : BigDecimal.valueOf(properties.speedKph()).setScale(2, RoundingMode.HALF_UP),
                            fix.headingDegrees(), trip.dispatchPlate(), null)));
        }
        if (reports.isEmpty()) {
            return 0;
        }
        return (int) intake.record(scope, reports).stream().map(TrackingIntakeResult::outcome)
                .filter(TrackingIntakeOutcome.RECORDED::equals).count();
    }

    /** Origin (left at departure), then every stop with coordinates, in the planner's sequence. */
    static List<SimulatedRoute.Waypoint> route(OnRoadTrip trip, MasterReference origin, List<StopRow> stops,
            Map<UUID, MasterReference> places, OffsetDateTime now) {
        List<SimulatedRoute.Waypoint> route = new ArrayList<>();
        OffsetDateTime departed = trip.actualDepartureAt() != null ? trip.actualDepartureAt()
                : trip.plannedDepartureAt() != null && trip.plannedDepartureAt().isBefore(now)
                        ? trip.plannedDepartureAt() : now;
        if (origin != null && origin.hasCoordinates()) {
            route.add(new SimulatedRoute.Waypoint(origin.latitude().doubleValue(), origin.longitude().doubleValue(),
                    true, false, departed));
        }
        OffsetDateTime lastLeft = departed;
        for (StopRow stop : stops) {
            MasterReference place = stop.destinationId() == null ? null : places.get(stop.destinationId());
            boolean resolved = switch (stop.executionStatus()) {
                case "COMPLETED", "SKIPPED", "FAILED" -> true;
                default -> false;
            };
            if (resolved) {
                lastLeft = firstNonNull(stop.actualDepartureAt(), stop.actualArrivalAt(), lastLeft);
            }
            if (place == null || !place.hasCoordinates()) {
                continue;
            }
            boolean atStop = "ARRIVED".equals(stop.executionStatus()) || "IN_SERVICE".equals(stop.executionStatus());
            route.add(new SimulatedRoute.Waypoint(place.latitude().doubleValue(), place.longitude().doubleValue(),
                    resolved, atStop, resolved ? lastLeft : null));
        }
        return route;
    }

    private Map<UUID, MasterReference> originsByRun(UUID companyId, List<OnRoadTrip> trips) {
        Set<UUID> runIds = trips.stream().map(OnRoadTrip::planningRunId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (runIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, UUID> originIdByRun = new HashMap<>();
        for (PlanningRun run : planningRuns.findByIdInAndCompanyId(runIds, companyId)) {
            if (run.originId() != null) {
                originIdByRun.put(run.id(), run.originId());
            }
        }
        if (originIdByRun.isEmpty()) {
            return Map.of();
        }
        Map<UUID, MasterReference> originRefs = origins.findAllInCompany(Set.copyOf(originIdByRun.values()),
                companyId);
        Map<UUID, MasterReference> byRun = new HashMap<>();
        originIdByRun.forEach((run, originId) -> {
            MasterReference origin = originRefs.get(originId);
            if (origin != null) {
                byRun.put(run, origin);
            }
        });
        return byRun;
    }

    @SafeVarargs
    private static <T> T firstNonNull(T... values) {
        for (T value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }
}
