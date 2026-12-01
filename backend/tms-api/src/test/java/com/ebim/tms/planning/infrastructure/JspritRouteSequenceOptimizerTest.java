package com.ebim.tms.planning.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.planning.application.optimization.VrpProblem;
import com.ebim.tms.planning.application.optimization.VrpSolution;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The jsprit adapter on problems small enough to know the right answer by hand (ADR-034).
 *
 * <p>Locations sit on a line, kilometre {@code x}; driving is 60 km/h, so a kilometre is a minute.
 * The time limit is set far above what any of these takes, so the iteration bound ends every search
 * and the answers are the same on every machine.
 */
class JspritRouteSequenceOptimizerTest {

    private static final VrpProblem.Settings SETTINGS =
            new VrpProblem.Settings(400, 150, Duration.ofMinutes(5), 4711L, 50.0, true);

    private final JspritRouteSequenceOptimizer optimizer = new JspritRouteSequenceOptimizer();

    /** Index 0 is the depot at kilometre 0; index i is at {@code positions[i]}. */
    private static double[][] line(double... positions) {
        double[][] matrix = new double[positions.length][positions.length];
        for (int from = 0; from < positions.length; from++) {
            for (int to = 0; to < positions.length; to++) {
                matrix[from][to] = Math.abs(positions[from] - positions[to]);
            }
        }
        return matrix;
    }

    private static VrpProblem.Job job(String id, int location, int demand) {
        return new VrpProblem.Job(id, location, new int[] {demand}, 0, null, null, Set.of());
    }

    private static VrpProblem.Vehicle vehicle(String id, int capacity) {
        return new VrpProblem.Vehicle(id, new int[] {capacity}, 360, Double.MAX_VALUE, Set.of());
    }

    private static VrpProblem problem(double[][] matrix, List<VrpProblem.Vehicle> vehicles,
            List<VrpProblem.Job> jobs) {
        return new VrpProblem(0, matrix, matrix, vehicles, jobs, SETTINGS);
    }

    @Test
    @DisplayName("a zig-zag on a line is driven outwards in one pass")
    void sequencesALineOutwards() {
        double[][] matrix = line(0, 40, 10, 30, 20, 50);
        List<VrpProblem.Job> jobs = new ArrayList<>();
        for (int index = 1; index <= 5; index++) {
            jobs.add(job("J" + index, index, 1));
        }

        VrpSolution solution = optimizer.solve(problem(matrix, List.of(vehicle("V1", 100)), jobs));

        assertThat(solution.unassignedJobIds()).isEmpty();
        assertThat(solution.routes()).hasSize(1);
        // 10, 20, 30, 40, 50: locations 2, 4, 3, 1, 5.
        assertThat(solution.routes().getFirst().jobIds()).containsExactly("J2", "J4", "J3", "J1", "J5");
    }

    @Test
    @DisplayName("a time window beats distance: the early far stop is served first")
    void honoursTimeWindows() {
        double[][] matrix = line(0, 10, 50);
        // The near stop opens late; the far one closes early. Depart 06:00 (minute 360).
        VrpProblem.Job near = new VrpProblem.Job("NEAR", 1, new int[] {1}, 10, 480.0, 600.0, Set.of());
        VrpProblem.Job far = new VrpProblem.Job("FAR", 2, new int[] {1}, 10, null, 420.0, Set.of());

        VrpSolution solution = optimizer.solve(problem(matrix, List.of(vehicle("V1", 10)), List.of(near, far)));

        assertThat(solution.routes().getFirst().jobIds()).containsExactly("FAR", "NEAR");
        assertThat(solution.relaxedJobIds()).isEmpty();
    }

    @Test
    @DisplayName("capacity splits the day over two vehicles")
    void respectsCapacity() {
        double[][] matrix = line(0, 10, 12, 14, 16);
        List<VrpProblem.Job> jobs = List.of(job("A", 1, 6), job("B", 2, 6), job("C", 3, 6), job("D", 4, 6));

        VrpSolution solution = optimizer.solve(
                problem(matrix, List.of(vehicle("V1", 12), vehicle("V2", 12), vehicle("V3", 12)), jobs));

        assertThat(solution.unassignedJobIds()).isEmpty();
        assertThat(solution.routes()).hasSize(2);
        assertThat(solution.routes()).allSatisfy(route -> assertThat(route.jobIds()).hasSize(2));
    }

    @Test
    @DisplayName("what fits no vehicle comes back unassigned, never dropped")
    void reportsWhatCannotBePlaced() {
        double[][] matrix = line(0, 10, 20);
        VrpSolution solution = optimizer.solve(
                problem(matrix, List.of(vehicle("V1", 5)), List.of(job("OK", 1, 5), job("HUGE", 2, 50))));

        assertThat(solution.unassignedJobIds()).containsExactly("HUGE");
        assertThat(solution.routes().getFirst().jobIds()).containsExactly("OK");
    }

    @Test
    @DisplayName("a window nobody can meet is planned late, and said to be late")
    void relaxesAnImpossibleWindow() {
        double[][] matrix = line(0, 100);
        // 100 minutes away, closes 30 minutes after departure.
        VrpProblem.Job late = new VrpProblem.Job("LATE", 1, new int[] {1}, 5, null, 390.0, Set.of());

        VrpSolution solution = optimizer.solve(problem(matrix, List.of(vehicle("V1", 10)), List.of(late)));

        assertThat(solution.unassignedJobIds()).isEmpty();
        assertThat(solution.relaxedJobIds()).containsExactly("LATE");
    }

    @Test
    @DisplayName("the shift is hard: a stop that cannot be reached in time stays unplanned")
    void shiftIsHard() {
        double[][] matrix = line(0, 10, 900);
        VrpProblem.Vehicle shift = new VrpProblem.Vehicle("V1", new int[] {10}, 360, 360 + 600, Set.of());

        VrpSolution solution = optimizer.solve(
                problem(matrix, List.of(shift), List.of(job("NEAR", 1, 1), job("FAR", 2, 1))));

        assertThat(solution.unassignedJobIds()).containsExactly("FAR");
    }

    @Test
    @DisplayName("skills keep a job off a vehicle that cannot take it")
    void respectsSkills() {
        double[][] matrix = line(0, 10, 20);
        VrpProblem.Vehicle low = new VrpProblem.Vehicle("LOW", new int[] {10}, 360, Double.MAX_VALUE, Set.of());
        VrpProblem.Vehicle tall = new VrpProblem.Vehicle("TALL", new int[] {10}, 360, Double.MAX_VALUE,
                Set.of("H1"));
        VrpProblem.Job needsTall = new VrpProblem.Job("T", 2, new int[] {1}, 0, null, null, Set.of("H1"));

        VrpSolution solution = optimizer.solve(problem(matrix, List.of(low, tall), List.of(needsTall)));

        assertThat(solution.routes()).singleElement()
                .satisfies(route -> assertThat(route.vehicleId()).isEqualTo("TALL"));
    }

    @Test
    @DisplayName("the same problem and seed give the same answer twice")
    void isDeterministic() {
        double[][] matrix = line(0, 33, 7, 21, 48, 2, 39, 15, 27, 44, 11);
        List<VrpProblem.Job> jobs = new ArrayList<>();
        for (int index = 1; index < matrix.length; index++) {
            jobs.add(job("J" + index, index, 3));
        }
        List<VrpProblem.Vehicle> fleet = List.of(vehicle("V1", 12), vehicle("V2", 12), vehicle("V3", 12));

        VrpSolution first = optimizer.solve(problem(matrix, fleet, jobs));
        VrpSolution second = optimizer.solve(problem(matrix, fleet, jobs));

        assertThat(second.routes()).isEqualTo(first.routes());
        assertThat(second.unassignedJobIds()).isEqualTo(first.unassignedJobIds());
    }
}
