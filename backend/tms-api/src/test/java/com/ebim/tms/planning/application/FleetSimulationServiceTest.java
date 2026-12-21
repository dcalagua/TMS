package com.ebim.tms.planning.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ebim.tms.planning.application.FleetSimulationRequest.Kind;
import com.ebim.tms.planning.application.FleetSimulationRequest.Scenario;
import com.ebim.tms.planning.application.FleetSimulationView.Recommendation;
import com.ebim.tms.planning.application.FleetSimulationView.ScenarioResult;
import com.ebim.tms.planning.application.FleetSimulationView.Status;
import com.ebim.tms.planning.application.PlanningProposal.ProposedTrip;
import com.ebim.tms.planning.application.optimization.RouteOptimizationProperties;
import com.ebim.tms.planning.infrastructure.JspritRouteSequenceOptimizer;
import com.ebim.tms.routing.application.RoutingProperties;
import com.ebim.tms.routing.infrastructure.LocalGeodesicRoutingProvider;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.reference.EmissionFactorLookupPort;
import com.ebim.tms.shared.reference.FuelType;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.PlannableOrder;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.VehicleLookupPort;
import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * The fleet simulator (ADR-040) on a 60-stop day over Lima with the real optimiser,
 * iteration-bounded so the answers are machine-independent. Pricing and emission factors are
 * stubbed: what is under test is how scenarios are built, measured, compared and recommended.
 */
class FleetSimulationServiceTest {

    private static final UUID COMPANY = SyntheticPlanningDay.id("company");
    private static final UUID RUN = SyntheticPlanningDay.id("run");
    private static final CompanyScope SCOPE = new CompanyScope(COMPANY, "GVN", "Grupo Valle Norte", "America/Lima",
            SyntheticPlanningDay.id("org"), "ORG", "Org", Set.of());
    /** Every truck type of the synthetic day has a factor of 0.5 kg CO2e/km. */
    private static final BigDecimal FACTOR = new BigDecimal("0.5");

    private AutoPlanningService autoPlanning;
    private ProposalPricer pricer;
    private EmissionFactorLookupPort emissions;
    private VehicleLookupPort vehicles;
    private FleetSimulationService service;
    private SyntheticPlanningDay day;

    @BeforeEach
    void setUp() {
        day = SyntheticPlanningDay.of(60, 4, 11L);
        autoPlanning = mock(AutoPlanningService.class);
        pricer = mock(ProposalPricer.class);
        emissions = mock(EmissionFactorLookupPort.class);
        vehicles = mock(VehicleLookupPort.class);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        TravelMatrix travel = geodesicMatrix(day, List.of());
        when(autoPlanning.simulationDay(eq(SCOPE), eq(RUN), any())).thenAnswer(call -> {
            Set<UUID> extra = call.getArgument(2);
            return new AutoPlanningService.SimulationDay(day.input(extra.isEmpty() ? travel
                    : geodesicMatrix(day, List.copyOf(extra))), 2, day.places);
        });
        when(vehicles.findAssignableInCompany(COMPANY)).thenReturn(day.vehicles);
        // S/ 300 per trip, whatever it is - enough to see deltas and the recommendation's tie-break.
        when(pricer.price(eq(COMPANY), any(), any())).thenAnswer(call -> {
            List<ProposedTrip> trips = call.getArgument(2);
            return ProposalPricing.of(BigDecimal.valueOf(300L * trips.size()), "PEN", trips.size(), trips.size(), 0);
        });
        when(emissions.factorsOf(any(), eq(COMPANY))).thenAnswer(call -> {
            Set<UUID> types = call.getArgument(0);
            Map<UUID, EmissionFactorLookupPort.EmissionFactor> factors = new HashMap<>();
            types.forEach(type -> factors.put(type,
                    new EmissionFactorLookupPort.EmissionFactor(type, "T", "Camión", FuelType.DIESEL, FACTOR)));
            return factors;
        });

        RouteOptimizationProperties bounded = new RouteOptimizationProperties(150, 80, Duration.ofMinutes(5), 4711L, 50.0);
        OptimizedVrpPlanningEngine engine = new OptimizedVrpPlanningEngine(new JspritRouteSequenceOptimizer(), bounded);
        service = new FleetSimulationService(autoPlanning, engine, pricer, emissions, vehicles,
                FleetSimulationProperties.defaults(), bounded, transactions);
    }

    @AfterEach
    void tearDown() {
        service.shutdown();
    }

    private static TravelMatrix geodesicMatrix(SyntheticPlanningDay day, List<UUID> extraDepots) {
        LocalGeodesicRoutingProvider geodesic = new LocalGeodesicRoutingProvider(
                new RoutingProperties(null, null, null, null, null, null, null, null), Clock.systemUTC());
        List<UUID> ids = new ArrayList<>(day.placeIds());
        ids.addAll(extraDepots);
        Map<GeoPoint, UUID> idByPoint = new java.util.LinkedHashMap<>();
        List<GeoPoint> points = new ArrayList<>();
        for (UUID id : ids) {
            if (!day.places.containsKey(id)) {
                continue;
            }
            GeoPoint point = day.pointOf(id);
            if (idByPoint.putIfAbsent(point, id) == null) {
                points.add(point);
            }
        }
        TravelMatrix.Builder builder = new TravelMatrix.Builder();
        Map<RoutingPort.Leg, com.ebim.tms.shared.reference.TravelEstimate> legs = geodesic.matrix(points, points);
        legs.forEach((leg, estimate) -> builder.add(idByPoint.get(leg.origin()), idByPoint.get(leg.destination()),
                estimate));
        return builder.build();
    }

    private static Scenario fleetOf(int vehicles) {
        return new Scenario(Kind.FLEET_SIZE, vehicles, null, null, null, null, null);
    }

    private static ScenarioResult byId(FleetSimulationView view, String id) {
        return view.scenarios().stream().filter(result -> result.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("a fleet sweep: baseline first, copies flagged, the smallest fleet that serves everything on time recommended")
    void fleetSweep() {
        FleetSimulationView view = service.simulate(SCOPE, RUN, new FleetSimulationRequest(
                List.of(fleetOf(1), fleetOf(2), fleetOf(3), fleetOf(6))));

        assertThat(view.scenarios()).extracting(ScenarioResult::id).containsExactly("S0", "S1", "S2", "S3", "S4");
        assertThat(view.baselineId()).isEqualTo("S0");
        assertThat(view.orders()).isEqualTo(60);
        assertThat(view.excludedByCalendar()).isEqualTo(2);
        assertThat(view.availableVehicles()).isEqualTo(4);
        assertThat(view.scenarios()).allSatisfy(result -> assertThat(result.status()).isEqualTo(Status.SOLVED));

        ScenarioResult one = byId(view, "S1");
        ScenarioResult six = byId(view, "S4");
        assertThat(one.fleetSize()).isEqualTo(1);
        assertThat(one.virtualVehicles()).isZero();
        assertThat(six.fleetSize()).isEqualTo(6);
        assertThat(six.virtualVehicles()).isEqualTo(2);
        // One truck cannot serve 60 stops in a 10-hour shift; the day is accounted for anyway.
        assertThat(one.lateOrders() + one.unplannedOrders()).isPositive();
        assertThat(view.scenarios()).allSatisfy(result ->
                assertThat(result.plannedOrders() + result.unplannedOrders()).isEqualTo(60));

        ScenarioResult recommended = view.scenarios().stream().filter(ScenarioResult::recommended).findFirst()
                .orElseThrow();
        assertThat(view.recommendedId()).isEqualTo(recommended.id());
        assertThat(view.recommendation()).isEqualTo(Recommendation.ALL_ON_TIME_FEWEST_VEHICLES);
        assertThat(recommended.allOnTime()).isTrue();
        assertThat(view.scenarios().stream().filter(ScenarioResult::allOnTime))
                .allSatisfy(onTime -> assertThat(onTime.vehiclesUsed()).isGreaterThanOrEqualTo(recommended.vehiclesUsed()));
    }

    @Test
    @DisplayName("every solved scenario is priced, charged CO2 and compared with the baseline in the same currency")
    void costCo2AndDeltas() {
        FleetSimulationView view = service.simulate(SCOPE, RUN,
                new FleetSimulationRequest(List.of(fleetOf(2), fleetOf(5))));

        ScenarioResult baseline = byId(view, "S0");
        assertThat(baseline.estimatedCost()).isEqualByComparingTo(BigDecimal.valueOf(300L * baseline.trips()));
        assertThat(baseline.currency()).isEqualTo("PEN");
        assertThat(baseline.costDeltaVsBaseline()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(baseline.co2Kg()).isEqualByComparingTo(
                baseline.totalDistanceKm().multiply(FACTOR).setScale(1, java.math.RoundingMode.HALF_UP));
        assertThat(baseline.co2CoveredTrips()).isEqualTo(baseline.trips());

        ScenarioResult five = byId(view, "S2");
        assertThat(five.costDeltaVsBaseline())
                .isEqualByComparingTo(five.estimatedCost().subtract(baseline.estimatedCost()));
        assertThat(five.distanceDeltaKmVsBaseline())
                .isEqualByComparingTo(five.totalDistanceKm().subtract(baseline.totalDistanceKm()));
    }

    @Test
    @DisplayName("a copied truck is priced as the truck it copies, never under an id nobody knows")
    void copiesArePricedAsTheirTemplate() {
        Set<UUID> realIds = new java.util.HashSet<>();
        day.vehicles.forEach(vehicle -> realIds.add(vehicle.id()));
        when(pricer.price(eq(COMPANY), any(), any())).thenAnswer(call -> {
            List<ProposedTrip> trips = call.getArgument(2);
            PlanningInput input = call.getArgument(1);
            assertThat(trips).allSatisfy(trip -> assertThat(realIds).contains(trip.vehicleId()));
            assertThat(input.vehicles()).allSatisfy(vehicle -> assertThat(realIds).contains(vehicle.id()));
            return ProposalPricing.of(BigDecimal.TEN, "PEN", trips.size(), 0, 1);
        });

        FleetSimulationView view = service.simulate(SCOPE, RUN, new FleetSimulationRequest(List.of(fleetOf(7))));

        assertThat(byId(view, "S1").virtualVehicles()).isEqualTo(3);
        assertThat(byId(view, "S1").estimatedCost()).isNotNull();
        // One trip priced short of a charge: the scenario says so beside its cost.
        assertThat(byId(view, "S1").costIncompleteTrips()).isEqualTo(1);
    }

    @Test
    @DisplayName("wider windows never make more stops late than the windows as they are")
    void widerWindows() {
        FleetSimulationView view = service.simulate(SCOPE, RUN, new FleetSimulationRequest(List.of(
                new Scenario(Kind.WIDER_WINDOWS, null, null, null, 60, null, null))));

        assertThat(byId(view, "S1").status()).isEqualTo(Status.SOLVED);
        assertThat(byId(view, "S1").windowMinutes()).isEqualTo(60);
        assertThat(byId(view, "S1").lateOrders()).isLessThanOrEqualTo(byId(view, "S0").lateOrders());
    }

    @Test
    @DisplayName("a second depot sends part of the fleet from Callao; a depot the day cannot see is reported, not fatal")
    void secondDepot() {
        FleetSimulationView view = service.simulate(SCOPE, RUN, new FleetSimulationRequest(List.of(
                new Scenario(Kind.SECOND_DEPOT, null, null, null, null, SyntheticPlanningDay.CALLAO, 2),
                new Scenario(Kind.SECOND_DEPOT, null, null, null, null, SyntheticPlanningDay.id("nowhere"), 2))));

        ScenarioResult callao = byId(view, "S1");
        assertThat(callao.status()).isEqualTo(Status.SOLVED);
        assertThat(callao.depotCode()).isEqualTo("CD-CALLAO");
        assertThat(callao.vehiclesAtDepot()).isEqualTo(2);
        assertThat(callao.plannedOrders() + callao.unplannedOrders()).isEqualTo(60);

        ScenarioResult nowhere = byId(view, "S2");
        assertThat(nowhere.status()).isEqualTo(Status.INVALID);
        assertThat(nowhere.invalidReason()).isEqualTo(FleetSimulationView.InvalidReason.DEPOT_NOT_FOUND);
        assertThat(nowhere.recommended()).isFalse();
    }

    @Test
    @DisplayName("an unknown vehicle type is an invalid scenario; too many scenarios is a bad request")
    void validation() {
        FleetSimulationView view = service.simulate(SCOPE, RUN, new FleetSimulationRequest(List.of(
                new Scenario(Kind.FLEET_SIZE, 3, SyntheticPlanningDay.id("no-such-type"), null, null, null, null))));
        assertThat(byId(view, "S1").status()).isEqualTo(Status.INVALID);
        assertThat(byId(view, "S1").invalidReason())
                .isEqualTo(FleetSimulationView.InvalidReason.UNKNOWN_VEHICLE_TYPE);

        List<Scenario> nine = new ArrayList<>();
        for (int size = 1; size <= 9; size++) {
            nine.add(fleetOf(size));
        }
        assertThatThrownBy(() -> service.simulate(SCOPE, RUN, new FleetSimulationRequest(nine)))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    @DisplayName("widening a window stays inside the day")
    void widenStaysInsideTheDay() {
        PlannableOrder early = day.orders.get(0);
        PlannableOrder windowed = FleetSimulationService.widen(new PlannableOrder(early.id(), early.orderNumber(),
                early.originId(), early.destinationId(), null, null, early.serviceDate(), "NORMAL",
                LocalTime.of(0, 20), LocalTime.of(23, 30), BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, null, null,
                early.allocated()), 45);
        assertThat(windowed.requestedWindowStart()).isEqualTo(LocalTime.MIDNIGHT);
        assertThat(windowed.requestedWindowEnd()).isEqualTo(LocalTime.of(23, 59));
        assertThat(Optional.ofNullable(FleetSimulationService.widen(early, 30))).isPresent();
    }
}
