package com.ebim.tms.planning.application.optimization;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.planning.infrastructure.JspritRouteSequenceOptimizer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The zone split for large days (ADR-034 scale addendum), on problems built on a plane: kilometres
 * are straight lines, a kilometre is a minute. Iteration-bounded, so every answer is the same on
 * every machine.
 */
class PartitionedRouteSequenceOptimizerTest {

    private static final VrpProblem.Settings SETTINGS =
            new VrpProblem.Settings(150, 80, Duration.ofMinutes(5), 4711L, 50.0, true);

    /** Index 0 and 1 are depots (west and east); jobs follow. */
    private static final class Plane {

        final List<double[]> points = new ArrayList<>();

        Plane() {
            points.add(new double[] {0, 0});
            points.add(new double[] {100, 0});
        }

        int add(double x, double y) {
            points.add(new double[] {x, y});
            return points.size() - 1;
        }

        double[][] matrix() {
            double[][] km = new double[points.size()][points.size()];
            for (int a = 0; a < points.size(); a++) {
                for (int b = 0; b < points.size(); b++) {
                    km[a][b] = Math.hypot(points.get(a)[0] - points.get(b)[0], points.get(a)[1] - points.get(b)[1]);
                }
            }
            return km;
        }
    }

    private static VrpProblem.Job job(String id, int location) {
        return new VrpProblem.Job(id, location, new int[] {1}, 2, null, null, Set.of());
    }

    private static VrpProblem.Vehicle vehicle(String id, int capacity, Integer start) {
        return new VrpProblem.Vehicle(id, new int[] {capacity}, 360, Double.MAX_VALUE, Set.of(), start);
    }

    /** {@code jobs} jobs scattered around two centres, x 10 and x 90. */
    private static VrpProblem scattered(int jobs, List<VrpProblem.Vehicle> fleet) {
        Plane plane = new Plane();
        Random random = new Random(7);
        List<VrpProblem.Job> list = new ArrayList<>();
        for (int index = 0; index < jobs; index++) {
            double centre = index % 2 == 0 ? 10 : 90;
            list.add(job("J" + index, plane.add(centre + random.nextGaussian() * 4, random.nextGaussian() * 4)));
        }
        double[][] km = plane.matrix();
        return new VrpProblem(0, km, km, fleet, list, SETTINGS);
    }

    private static List<VrpProblem.Vehicle> fleet(int count, int capacity, Integer start) {
        List<VrpProblem.Vehicle> fleet = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            fleet.add(vehicle((start == null ? "V" : "D" + start + "-") + index, capacity, start));
        }
        return fleet;
    }

    @Test
    @DisplayName("below the threshold the delegate solves the problem whole, once")
    void smallProblemsAreNotSplit() {
        AtomicInteger calls = new AtomicInteger();
        RouteSequenceOptimizer counting = new RouteSequenceOptimizer() {
            @Override
            public String algorithm() {
                return "COUNTING";
            }

            @Override
            public VrpSolution solve(VrpProblem problem) {
                calls.incrementAndGet();
                assertThat(problem.jobs()).hasSize(40);
                return new VrpSolution("COUNTING", List.of(), List.of(), List.of(), 0, 0);
            }
        };
        try (PartitionedRouteSequenceOptimizer split = new PartitionedRouteSequenceOptimizer(counting, 50, 20, 2)) {
            split.solve(scattered(40, fleet(4, 30, null)));
        }
        assertThat(calls).hasValue(1);
    }

    @Test
    @DisplayName("a large day is split into zones: every job placed exactly once, one route per truck, same answer twice")
    void splitDayKeepsEveryJob() {
        VrpProblem problem = scattered(120, fleet(6, 30, null));
        try (PartitionedRouteSequenceOptimizer split =
                new PartitionedRouteSequenceOptimizer(new JspritRouteSequenceOptimizer(), 50, 60, 2)) {
            VrpSolution first = split.solve(problem);
            VrpSolution again = split.solve(problem);

            List<String> placed = first.routes().stream().flatMap(route -> route.jobIds().stream()).toList();
            assertThat(placed).doesNotHaveDuplicates();
            assertThat(placed.size() + first.unassignedJobIds().size()).isEqualTo(120);
            assertThat(first.unassignedJobIds()).isEmpty();
            assertThat(first.routes().stream().map(VrpSolution.Route::vehicleId)).doesNotHaveDuplicates();
            assertThat(again.routes()).isEqualTo(first.routes());
        }
    }

    @Test
    @DisplayName("zones are compact: no truck crosses between the two centres")
    void zonesFollowTheGeography() {
        VrpProblem problem = scattered(120, fleet(6, 30, null));
        try (PartitionedRouteSequenceOptimizer split =
                new PartitionedRouteSequenceOptimizer(new JspritRouteSequenceOptimizer(), 50, 60, 2)) {
            VrpSolution solution = split.solve(problem);
            for (VrpSolution.Route route : solution.routes()) {
                Set<Boolean> sides = new HashSet<>();
                for (String jobId : route.jobIds()) {
                    // Even jobs sit around x 10, odd ones around x 90 (see scattered()).
                    sides.add(Integer.parseInt(jobId.substring(1)) % 2 == 0);
                }
                assertThat(sides).as("route of %s", route.vehicleId()).hasSize(1);
            }
        }
    }

    @Test
    @DisplayName("multi-depot: each depot's trucks serve the jobs near that depot")
    void multiDepotSendsEachTruckFromItsOwnDepot() {
        List<VrpProblem.Vehicle> trucks = new ArrayList<>(fleet(3, 30, 0));
        trucks.addAll(fleet(3, 30, 1));
        VrpProblem problem = scattered(120, trucks);
        try (PartitionedRouteSequenceOptimizer split =
                new PartitionedRouteSequenceOptimizer(new JspritRouteSequenceOptimizer(), 50, 60, 2)) {
            VrpSolution solution = split.solve(problem);

            assertThat(solution.unassignedJobIds()).isEmpty();
            for (VrpSolution.Route route : solution.routes()) {
                boolean west = route.vehicleId().startsWith("D0-");
                assertThat(route.jobIds()).allSatisfy(jobId ->
                        assertThat(Integer.parseInt(jobId.substring(1)) % 2 == 0).isEqualTo(west));
            }
        }
    }

    @Test
    @DisplayName("what a zone cannot place goes to the trucks no zone used")
    void leftoversGoToIdleTrucks() {
        // Eight trucks of capacity 16 for 120 unit jobs: zones get four trucks each but the search
        // may leave some unused; whatever a zone overflows is retried on the idle ones.
        VrpProblem problem = scattered(120, fleet(8, 16, null));
        try (PartitionedRouteSequenceOptimizer split =
                new PartitionedRouteSequenceOptimizer(new JspritRouteSequenceOptimizer(), 50, 60, 2)) {
            VrpSolution solution = split.solve(problem);
            int placed = solution.routes().stream().mapToInt(route -> route.jobIds().size()).sum();
            assertThat(placed + solution.unassignedJobIds().size()).isEqualTo(120);
            assertThat(placed).isEqualTo(120);
        }
    }
}
