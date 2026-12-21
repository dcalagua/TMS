package com.ebim.tms.intelligence.application.drivin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ebim.tms.intelligence.application.drivin.DrivinComparisonView.SideView;
import com.ebim.tms.planning.application.OptimizedVrpPlanningEngine;
import com.ebim.tms.planning.application.PlanningTravelResolver;
import com.ebim.tms.planning.application.RouteComparisonResult.CapacitySource;
import com.ebim.tms.planning.application.RouteComparisonSimulator;
import com.ebim.tms.planning.application.optimization.RouteOptimizationProperties;
import com.ebim.tms.planning.infrastructure.JspritRouteSequenceOptimizer;
import com.ebim.tms.routing.application.RoutingProperties;
import com.ebim.tms.routing.infrastructure.LocalGeodesicRoutingProvider;
import com.ebim.tms.shared.geocoding.GeocodeQuery;
import com.ebim.tms.shared.geocoding.GeocodeResult;
import com.ebim.tms.shared.geocoding.GeocodingPort;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.TravelEstimate;
import com.ebim.tms.shared.security.CompanyScope;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * The comparator end to end on the demo file ({@code docs/demo/valle-norte-samples/drivin-export-rutas.csv}),
 * with the real optimiser and the local geodesic ruler - no database, no network, no AI.
 */
class DrivinComparisonServiceTest {

    static final Path SAMPLE = Path.of("../../docs/demo/valle-norte-samples/drivin-export-rutas.csv");

    private static final LocalGeodesicRoutingProvider GEODESIC = new LocalGeodesicRoutingProvider(
            new RoutingProperties(null, null, null, null, null, null, null, null), Clock.systemUTC());

    /** Routing with no vendor and an empty cache: every leg is the local estimate. */
    static final RoutingPort LOCAL_ROUTING = new RoutingPort() {
        @Override
        public Optional<TravelEstimate> estimate(UUID companyId, GeoPoint origin, GeoPoint destination) {
            return GEODESIC.estimate(origin, destination);
        }

        @Override
        public Map<Leg, TravelEstimate> matrix(UUID companyId, List<GeoPoint> origins, List<GeoPoint> destinations) {
            return Map.of();
        }

        @Override
        public Optional<TravelEstimate> quickEstimate(GeoPoint origin, GeoPoint destination) {
            return GEODESIC.estimate(origin, destination);
        }
    };

    static final GeocodingPort NO_GEOCODER = new GeocodingPort() {
        @Override
        public String providerName() {
            return "DISABLED";
        }

        @Override
        public boolean isAvailable() {
            return false;
        }

        @Override
        public GeocodeResult geocode(GeocodeQuery query, int limit) {
            throw new AssertionError("must not geocode when unavailable");
        }
    };

    static RouteComparisonSimulator simulator() {
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        RouteOptimizationProperties settings =
                new RouteOptimizationProperties(1500, 300, Duration.ofMinutes(5), 4711L, 50.0);
        return new RouteComparisonSimulator(new OptimizedVrpPlanningEngine(new JspritRouteSequenceOptimizer(), settings),
                new PlanningTravelResolver(LOCAL_ROUTING), LOCAL_ROUTING, settings, transactions);
    }

    static CompanyScope scope() {
        return new CompanyScope(UUID.randomUUID(), "QAS-VALLE-NORTE", "Grupo Valle Norte", "America/Lima",
                UUID.randomUUID(), "QAS", "Valle Norte", java.util.Set.of());
    }

    @Test
    void theDemoFileShowsAClearSavingOnOneRuler() throws IOException {
        byte[] content = Files.readAllBytes(SAMPLE);
        DrivinComparisonService service = new DrivinComparisonService(simulator(), NO_GEOCODER);

        DrivinComparisonView view = service.compare(scope(), content, "drivin-export-rutas.csv",
                new DrivinComparisonService.Options(new BigDecimal("3.50"), null, null, null, null));

        System.out.printf("DRIVIN: %d vehicles, %s km, %s h, %d late, util %s%% | EBIM: %d vehicles, %s km, %s h, %d late,"
                + " util %s%% | saving %s%% km, %d vehicles, cost %s, co2 %s kg, %d ms%n",
                view.drivin().vehiclesUsed(), view.drivin().km(), view.drivin().hours(), view.drivin().lateStops(),
                view.drivin().utilisationPercent(), view.ebim().vehiclesUsed(), view.ebim().km(), view.ebim().hours(),
                view.ebim().lateStops(), view.ebim().utilisationPercent(), view.savings().kmPercent(),
                view.savings().vehicles(), view.savings().cost(), view.savings().co2Kg(), view.optimisationMillis());

        assertThat(view.rowsRead()).isEqualTo(80);
        assertThat(view.excludedStops()).hasSize(2);
        assertThat(view.drivin().stops()).isEqualTo(78);
        assertThat(view.ebim().stops()).isEqualTo(78);
        assertThat(view.ebim().unplannedStops()).isZero();
        assertThat(view.drivin().routes()).hasSize(7);
        assertThat(view.depotSource()).isEqualTo(DrivinComparisonView.DepotSource.FILE);
        assertThat(view.capacitySource()).isEqualTo(CapacitySource.FILE);
        assertThat(view.distanceMode()).isEqualTo(DrivinComparisonView.DistanceMode.ESTIMATED);
        assertThat(view.drivin().reportedKm()).isNotNull();
        assertThat(view.ebim().km()).isLessThan(view.drivin().km());
        assertThat(view.ebim().vehiclesUsed()).isLessThan(view.drivin().vehiclesUsed());
        assertThat(view.savings().kmPercent()).isGreaterThan(new BigDecimal("15"));
        assertThat(view.ebim().lateStops()).isLessThanOrEqualTo(view.drivin().lateStops());
        assertThat(view.drivin().cost()).isEqualByComparingTo(view.drivin().km().multiply(new BigDecimal("3.50")));
        // Every route has a drawable path: the depot, then one point per distinct place.
        view.ebim().routes().forEach(route -> assertThat(route.path()).hasSizeGreaterThan(1));
    }

    @Test
    void savingsAreDrivinMinusEbimOverDrivin() {
        SideView drivin = new SideView(7, 78, 0, new BigDecimal("400.0"), new BigDecimal("20.0"), 1200, 6,
                new BigDecimal("40.0"), new BigDecimal("1400.00"), new BigDecimal("340"), null, List.of());
        SideView ebim = new SideView(5, 78, 0, new BigDecimal("276.0"), new BigDecimal("16.0"), 960, 2,
                new BigDecimal("56.0"), new BigDecimal("966.00"), new BigDecimal("235"), null, List.of());

        DrivinComparisonView.Savings savings = DrivinComparisonService.savings(drivin, ebim);

        assertThat(savings.kmPercent()).isEqualByComparingTo("31.0");
        assertThat(savings.km()).isEqualByComparingTo("124.0");
        assertThat(savings.hoursPercent()).isEqualByComparingTo("20.0");
        assertThat(savings.vehicles()).isEqualTo(2);
        assertThat(savings.lateStops()).isEqualTo(4);
        assertThat(savings.cost()).isEqualByComparingTo("434.00");
        assertThat(savings.costPercent()).isEqualByComparingTo("31.0");
        assertThat(savings.co2Kg()).isEqualByComparingTo("105");
    }

    @Test
    void noCostWithoutACostPerKm() {
        SideView side = new SideView(1, 1, 0, BigDecimal.TEN, BigDecimal.ONE, 60, 0, null, null, BigDecimal.ONE, null,
                List.of());
        assertThat(DrivinComparisonService.savings(side, side).cost()).isNull();
        assertThat(DrivinComparisonService.percent(BigDecimal.ONE, BigDecimal.ZERO)).isEqualByComparingTo("0");
    }
}
