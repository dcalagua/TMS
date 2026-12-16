package com.ebim.tms.planning.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;

import com.ebim.tms.planning.application.optimization.PartitionedRouteSequenceOptimizer;
import com.ebim.tms.planning.application.optimization.RouteOptimizationProperties;
import com.ebim.tms.planning.infrastructure.JspritRouteSequenceOptimizer;
import com.ebim.tms.routing.application.RoutingProperties;
import com.ebim.tms.routing.application.RoutingService;
import com.ebim.tms.routing.application.port.TravelEstimateBulkCachePort;
import com.ebim.tms.routing.application.port.TravelEstimateCachePort;
import com.ebim.tms.routing.infrastructure.LocalGeodesicRoutingProvider;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Route optimisation at real scale (ADR-034 scale addendum): 100 / 300 / 500 / 800 stops with 10-40
 * vehicles, time windows and capacities, over metropolitan Lima ({@link SyntheticPlanningDay}),
 * distances from the local geodesic estimator through the production chain
 * ({@code RoutingService.matrix} -> {@link PlanningTravelResolver}).
 *
 * <p><b>Two modes.</b>
 *
 * <ul>
 *   <li>{@link #ciSizedDay()} always runs: 100 stops, 10 vehicles, an iteration-bounded search (so
 *       the answer is the same on every machine) and the invariants a large day must keep - the
 *       matrix is complete and touched no table, every order is accounted for, and the optimiser
 *       beats {@code HEURISTIC_V1} on kilometres without adding late stops.</li>
 *   <li>{@link #fullBenchmark()} is the measured run behind the ADR table. Off by default - it takes
 *       about three minutes - and run by hand:
 *       <pre>
 * cd backend/tms-api
 * ./mvnw test -Dtest=VrpScaleBenchmarkTest -Dtms.benchmark=full [-Dtms.benchmark.sizes=500,800]
 *     [-Dtms.benchmark.mono=true]   # also solve each day whole, without zones, for comparison
 *       </pre>
 *       It prints one Markdown row per size and writes them to
 *       {@code target/vrp-benchmark.md}.</li>
 * </ul>
 */
class VrpScaleBenchmarkTest {

    private static final int[][] SIZES = {{100, 10}, {300, 20}, {500, 30}, {800, 40}};

    @Test
    @DisplayName("a 100-stop day: complete matrix, nothing lost, fewer km than HEURISTIC_V1, no more late stops")
    void ciSizedDay() {
        RouteOptimizationProperties bounded =
                new RouteOptimizationProperties(300, 150, Duration.ofMinutes(5), 4711L, 50.0);
        Row row = measure(100, 10, bounded, false);

        assertThat(row.legs()).isEqualTo(101 * 100);
        assertThat(row.tableCalls()).as("a geodesic matrix computes, it reads and writes no table").isZero();
        assertThat(row.optimized().plannedOrders() + row.optimized().unplannedOrders()).isEqualTo(100);
        assertThat(row.heuristic().plannedOrders() + row.heuristic().unplannedOrders()).isEqualTo(100);
        assertThat(row.optimized().totalDistanceKm()).isLessThan(row.heuristic().totalDistanceKm());
        assertThat(row.optimized().lateOrders()).isLessThanOrEqualTo(row.heuristic().lateOrders());
        assertThat(row.optimized().distanceEstimated()).isTrue();
    }

    @Test
    @Tag("benchmark")
    @EnabledIfSystemProperty(named = "tms.benchmark", matches = "full")
    @DisplayName("the measured run behind the ADR-034 scale table")
    void fullBenchmark() throws IOException {
        String only = System.getProperty("tms.benchmark.sizes");
        boolean mono = Boolean.getBoolean("tms.benchmark.mono");
        List<String> lines = new ArrayList<>();
        lines.add("| Stops | Vehicles | Matrix legs | Matrix ms | Matrix MB | V1 km | V1 late | VRP km | VRP trips"
                + " | VRP late | VRP unplanned | VRP s | Peak heap MB | km vs V1 |"
                + (mono ? " Whole-day km | Whole-day s |" : ""));
        lines.add("|---|---|---|---|---|---|---|---|---|---|---|---|---|---|" + (mono ? "---|---|" : ""));
        for (int[] size : SIZES) {
            if (only != null && !List.of(only.split(",")).contains(String.valueOf(size[0]))) {
                continue;
            }
            Row row = measure(size[0], size[1], RouteOptimizationProperties.defaults(), mono);
            String line = row.markdown(mono);
            lines.add(line);
            System.out.println("BENCH " + line);
        }
        Path out = Path.of("target", "vrp-benchmark.md");
        Files.createDirectories(out.getParent());
        Files.write(out, lines);
        lines.forEach(System.out::println);
    }

    // --- one size -----------------------------------------------------------------------------

    private record Row(int stops, int vehicles, int legs, long matrixMillis, double matrixMb, int tableCalls,
            PlanningKpis heuristic, PlanningKpis optimized, long optimizedMillis, double peakHeapMb,
            PlanningKpis whole, long wholeMillis) {

        String markdown(boolean mono) {
            double saving = 100.0 * (heuristic.totalDistanceKm().doubleValue() - optimized.totalDistanceKm().doubleValue())
                    / heuristic.totalDistanceKm().doubleValue();
            String line = String.format(java.util.Locale.ROOT,
                    "| %d | %d | %,d | %d | %.0f | %,.0f | %d | %,.0f | %d | %d | %d | %.1f | %.0f | -%.0f %% |",
                    stops, vehicles, legs, matrixMillis, matrixMb, heuristic.totalDistanceKm().doubleValue(),
                    heuristic.lateOrders(), optimized.totalDistanceKm().doubleValue(), optimized.trips(),
                    optimized.lateOrders(), optimized.unplannedOrders(), optimizedMillis / 1000.0, peakHeapMb, saving);
            if (mono && whole != null) {
                line += String.format(java.util.Locale.ROOT, " %,.0f | %.1f |", whole.totalDistanceKm().doubleValue(),
                        wholeMillis / 1000.0);
            }
            return line;
        }
    }

    private Row measure(int stops, int vehicles, RouteOptimizationProperties properties, boolean alsoWhole) {
        SyntheticPlanningDay day = SyntheticPlanningDay.of(stops, vehicles, 42L);

        // The production chain, with no road provider: RoutingService (bulk path) -> resolver.
        RoutingProperties routingProperties = new RoutingProperties(null, null, null, null, null, null, null, null);
        LocalGeodesicRoutingProvider geodesic = new LocalGeodesicRoutingProvider(routingProperties, Clock.systemUTC());
        TravelEstimateCachePort repository = mock(TravelEstimateCachePort.class);
        TravelEstimateBulkCachePort bulkStore = mock(TravelEstimateBulkCachePort.class);
        RoutingService routing = new RoutingService(repository, bulkStore, List.of(geodesic), geodesic,
                routingProperties, new SimpleMeterRegistry(), Clock.systemUTC());
        PlanningTravelResolver resolver = new PlanningTravelResolver(routing);

        long heapBefore = usedHeapAfterGc();
        long started = System.nanoTime();
        TravelMatrix travel = resolver.resolve(UUID.randomUUID(), day.placeIds(), day.places);
        long matrixMillis = (System.nanoTime() - started) / 1_000_000;
        double matrixMb = Math.max(0, usedHeapAfterGc() - heapBefore) / 1_048_576.0;
        int tableCalls = mockingDetails(repository).getInvocations().size()
                + mockingDetails(bulkStore).getInvocations().size();
        PlanningInput input = day.input(travel);

        PlanningProposal heuristic = new HeuristicPlanningEngine().plan(input);
        PlanningKpis heuristicKpis = ProposalMeter.measure(input, heuristic.trips(), heuristic.unplanned().size());

        PlanningKpis optimizedKpis;
        long optimizedMillis;
        double peakHeapMb;
        try (PartitionedRouteSequenceOptimizer optimizer = new PartitionedRouteSequenceOptimizer(
                new JspritRouteSequenceOptimizer(), properties.partitionFromJobs(), properties.jobsPerPartition(),
                properties.parallelism())) {
            OptimizedVrpPlanningEngine engine = new OptimizedVrpPlanningEngine(optimizer, properties);
            resetPeaks();
            started = System.nanoTime();
            PlanningProposal proposal = engine.plan(input);
            optimizedMillis = (System.nanoTime() - started) / 1_000_000;
            peakHeapMb = peakHeap() / 1_048_576.0;
            optimizedKpis = ProposalMeter.measure(input, proposal.trips(), proposal.unplanned().size());
        }

        PlanningKpis wholeKpis = null;
        long wholeMillis = 0;
        if (alsoWhole) {
            OptimizedVrpPlanningEngine whole = new OptimizedVrpPlanningEngine(new JspritRouteSequenceOptimizer(),
                    properties);
            started = System.nanoTime();
            PlanningProposal proposal = whole.plan(input);
            wholeMillis = (System.nanoTime() - started) / 1_000_000;
            wholeKpis = ProposalMeter.measure(input, proposal.trips(), proposal.unplanned().size());
        }
        return new Row(stops, vehicles, travel.legs().size(), matrixMillis, matrixMb, tableCalls, heuristicKpis,
                optimizedKpis, optimizedMillis, peakHeapMb, wholeKpis, wholeMillis);
    }

    private static long usedHeapAfterGc() {
        for (int i = 0; i < 3; i++) {
            System.gc();
        }
        Runtime runtime = Runtime.getRuntime();
        return runtime.totalMemory() - runtime.freeMemory();
    }

    private static void resetPeaks() {
        usedHeapAfterGc();
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            if (pool.getType() == MemoryType.HEAP) {
                pool.resetPeakUsage();
            }
        }
    }

    private static long peakHeap() {
        long peak = 0;
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            if (pool.getType() == MemoryType.HEAP) {
                peak += pool.getPeakUsage().getUsed();
            }
        }
        return peak;
    }
}
