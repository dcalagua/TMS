package com.ebim.tms.planning.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ebim.tms.planning.application.RouteComparisonProblem.BaselineRoute;
import com.ebim.tms.planning.application.RouteComparisonProblem.Stop;
import com.ebim.tms.planning.application.RouteComparisonResult.CapacitySource;
import com.ebim.tms.planning.application.optimization.RouteOptimizationProperties;
import com.ebim.tms.planning.infrastructure.JspritRouteSequenceOptimizer;
import com.ebim.tms.routing.application.RoutingProperties;
import com.ebim.tms.routing.infrastructure.LocalGeodesicRoutingProvider;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.TravelEstimate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

class RouteComparisonSimulatorTest {

    private static final LocalGeodesicRoutingProvider GEODESIC = new LocalGeodesicRoutingProvider(
            new RoutingProperties(null, null, null, null, null, null, null, null), Clock.systemUTC());

    private static final RoutingPort LOCAL = new RoutingPort() {
        @Override
        public Optional<TravelEstimate> estimate(UUID companyId, GeoPoint origin, GeoPoint destination) {
            return GEODESIC.estimate(origin, destination);
        }

        @Override
        public Map<Leg, TravelEstimate> matrix(UUID companyId, List<GeoPoint> origins, List<GeoPoint> destinations) {
            return GEODESIC.matrix(origins, destinations);
        }

        @Override
        public Optional<TravelEstimate> quickEstimate(GeoPoint origin, GeoPoint destination) {
            return GEODESIC.estimate(origin, destination);
        }
    };

    private final RouteComparisonSimulator simulator = simulator();

    private static RouteComparisonSimulator simulator() {
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        RouteOptimizationProperties settings =
                new RouteOptimizationProperties(800, 200, Duration.ofMinutes(5), 4711L, 50.0);
        return new RouteComparisonSimulator(new OptimizedVrpPlanningEngine(new JspritRouteSequenceOptimizer(), settings),
                new PlanningTravelResolver(LOCAL), LOCAL, settings, transactions);
    }

    private static Stop stop(String key, double lat, double lon, LocalTime windowEnd) {
        return new Stop(key, key, "Cliente " + key, null, BigDecimal.valueOf(lat), BigDecimal.valueOf(lon), null,
                windowEnd, 10, BigDecimal.valueOf(100), null);
    }

    /** Four stops east of the depot on one line; Drivin splits them over two zig-zagging trucks. */
    private static RouteComparisonProblem zigZag() {
        List<Stop> stops = List.of(stop("A", -12.0, -77.00, null), stop("B", -12.0, -76.98, null),
                stop("C", -12.0, -76.96, null), stop("D", -12.0, -76.94, LocalTime.of(6, 30)));
        return new RouteComparisonProblem(BigDecimal.valueOf(-12.0), BigDecimal.valueOf(-77.05), stops, List.of(
                new BaselineRoute("R1", "AAA-111", List.of("C", "A"), new BigDecimal("30.0"), null, null),
                new BaselineRoute("R2", "BBB-222", List.of("D", "B"), new BigDecimal("31.5"), null, null)));
    }

    @Test
    void theBaselineIsMeasuredExactlyAsGivenOnTheSameRuler() {
        RouteComparisonProblem problem = zigZag();
        RouteComparisonResult result = simulator.compare(UUID.randomUUID(), problem);

        RouteComparisonResult.Route r1 = result.baseline().routes().get(0);
        assertThat(r1.routeId()).isEqualTo("R1");
        assertThat(r1.stopKeys()).containsExactly("C", "A");
        BigDecimal expected = km(-12.0, -77.05, -12.0, -76.96).add(km(-12.0, -76.96, -12.0, -77.00));
        assertThat(r1.km()).isEqualByComparingTo(expected.setScale(1, RoundingMode.HALF_UP));
        assertThat(r1.path()).hasSize(3);
        assertThat(result.baseline().reportedKm()).isEqualByComparingTo("61.5");
        assertThat(result.baseline().vehiclesUsed()).isEqualTo(2);
        assertThat(result.capacitySource()).isEqualTo(CapacitySource.LARGEST_ROUTE_LOAD);
        assertThat(result.distanceEstimated()).isTrue();
    }

    @Test
    void ebimPlansTheSameStopsWithTheSameFleetAndDrivesLess() {
        RouteComparisonResult result = simulator.compare(UUID.randomUUID(), zigZag());

        assertThat(result.ebim().stops()).isEqualTo(4);
        assertThat(result.ebim().unplannedStops()).isZero();
        assertThat(result.ebim().vehiclesUsed()).isLessThanOrEqualTo(2);
        assertThat(result.ebim().totalKm()).isLessThan(result.baseline().totalKm());
        assertThat(result.ebim().reportedKm()).isNull();
        assertThat(result.engine()).isEqualTo(OptimizedVrpPlanningEngine.NAME);
    }

    @Test
    void stopsAtTheSamePlaceShareOneLocationAndTheFleetCopiesTheFileCapacities() {
        List<Stop> stops = List.of(stop("A", -12.0, -77.0, null), stop("B", -12.0, -77.0, null));
        RouteComparisonProblem problem = new RouteComparisonProblem(BigDecimal.valueOf(-12.1),
                BigDecimal.valueOf(-77.1), stops,
                List.of(new BaselineRoute("R1", null, List.of("A", "B"), null, new BigDecimal("1000"), null)));

        RouteComparisonSimulator.Prepared prepared = RouteComparisonSimulator.prepare(problem);

        assertThat(prepared.places()).hasSize(2); // the depot and one shared place
        assertThat(prepared.baselineTrips().get(0).stopLocationIds()).hasSize(1);
        assertThat(prepared.vehicles().get(0).maxWeightKg()).isEqualByComparingTo("1000");
        assertThat(prepared.capacitySource()).isEqualTo(CapacitySource.FILE);
    }

    @Test
    void anEmptyOrDepotlessProblemIsRefused() {
        assertThatThrownBy(() -> RouteComparisonSimulator.prepare(new RouteComparisonProblem(BigDecimal.ONE,
                BigDecimal.ONE, List.of(), List.of()))).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> RouteComparisonSimulator.prepare(new RouteComparisonProblem(null, null,
                List.of(stop("A", -12, -77, null)), List.of(new BaselineRoute("R", null, List.of("A"), null, null,
                        null))))).isInstanceOf(InvalidRequestException.class);
    }

    private static BigDecimal km(double lat1, double lon1, double lat2, double lon2) {
        return GEODESIC.estimate(GeoPoint.of(BigDecimal.valueOf(lat1), BigDecimal.valueOf(lon1)),
                GeoPoint.of(BigDecimal.valueOf(lat2), BigDecimal.valueOf(lon2))).orElseThrow().distanceKm();
    }
}
