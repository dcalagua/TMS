package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.optimization.RouteSequenceOptimizer;
import com.ebim.tms.planning.application.optimization.VrpProblem;
import com.ebim.tms.planning.application.optimization.VrpSolution;
import com.graphhopper.jsprit.core.algorithm.VehicleRoutingAlgorithm;
import com.graphhopper.jsprit.core.algorithm.box.Jsprit;
import com.graphhopper.jsprit.core.algorithm.listener.IterationEndsListener;
import com.graphhopper.jsprit.core.algorithm.termination.IterationWithoutImprovementTermination;
import com.graphhopper.jsprit.core.algorithm.termination.TimeTermination;
import com.graphhopper.jsprit.core.problem.Location;
import com.graphhopper.jsprit.core.problem.VehicleRoutingProblem;
import com.graphhopper.jsprit.core.problem.job.Job;
import com.graphhopper.jsprit.core.problem.job.Service;
import com.graphhopper.jsprit.core.problem.solution.VehicleRoutingProblemSolution;
import com.graphhopper.jsprit.core.problem.solution.route.VehicleRoute;
import com.graphhopper.jsprit.core.problem.solution.route.activity.TourActivity;
import com.graphhopper.jsprit.core.problem.vehicle.VehicleImpl;
import com.graphhopper.jsprit.core.problem.vehicle.VehicleTypeImpl;
import com.graphhopper.jsprit.core.util.FastVehicleRoutingTransportCostsMatrix;
import com.graphhopper.jsprit.core.util.Solutions;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Component;

/**
 * {@link RouteSequenceOptimizer} on jsprit (ADR-034): a ruin-and-recreate metaheuristic for the
 * capacitated VRP with time windows, in plain Java.
 *
 * <h2>How a problem is solved</h2>
 *
 * <ol>
 *   <li><b>Strict pass.</b> Windows, capacities, skills and the shift are all hard.</li>
 *   <li><b>Relaxed pass</b>, only when the strict one left a job with a window unplaced. Those jobs
 *       lose their window and the problem is solved again: a delivery that will be late is still a
 *       delivery, and refusing to plan it would leave the customer with nothing (JOB 05's rule,
 *       "the shift refuses and the window is counted"). They come back in
 *       {@link VrpSolution#relaxedJobIds()} so the caller counts them as late.</li>
 * </ol>
 *
 * <h2>Determinism</h2>
 *
 * <p>One thread and a {@link Random} seeded from the problem's settings. The iteration bound is
 * what ends a test's search, so a test gets the same answer on every machine; the time limit is a
 * ceiling for a large production day and, when it is what stops the search, the answer may differ
 * between a fast and a slow machine. ADR-034 records that trade.
 *
 * <p><b>Still one thread at scale.</b> jsprit's own {@code THREADS} option was measured for the
 * ADR-034 scale addendum: with four threads the same seed and iteration bound gave three different
 * plans in three runs. A large day is parallelised one level up instead, by
 * {@code PartitionedRouteSequenceOptimizer}, whose zones are each solved here single-threaded.
 *
 * <h2>Costs</h2>
 *
 * <p>The objective is kilometres: one unit per km, a hundredth of a unit per driving minute as a
 * tie-break, and {@link VrpProblem.Settings#vehicleFixedCostKm()} for each vehicle opened. Waiting
 * and service time cost nothing - they are not something the sequence can save.
 */
@Component
public class JspritRouteSequenceOptimizer implements RouteSequenceOptimizer {

    public static final String ALGORITHM = "JSPRIT_VRPTW";

    private static final double COST_PER_MINUTE = 0.01;

    /** From this many jobs, construction and insertion are tuned for size (ADR-034 scale addendum). */
    static final int LARGE_PROBLEM_JOBS = 100;

    @Override
    public String algorithm() {
        return ALGORITHM;
    }

    @Override
    public VrpSolution solve(VrpProblem problem) {
        long started = System.nanoTime();
        if (problem.jobs().isEmpty() || problem.vehicles().isEmpty()) {
            return new VrpSolution(ALGORITHM, List.of(),
                    problem.jobs().stream().map(VrpProblem.Job::id).toList(), List.of(), 0, 0);
        }

        AtomicInteger iterations = new AtomicInteger();
        VehicleRoutingProblemSolution strict = search(problem, problem.jobs(), iterations);
        Set<String> unassigned = idsOf(strict.getUnassignedJobs());

        List<String> relaxed = new ArrayList<>();
        VehicleRoutingProblemSolution best = strict;
        if (problem.settings().relaxWindows() && !unassigned.isEmpty()) {
            List<VrpProblem.Job> second = new ArrayList<>(problem.jobs().size());
            for (VrpProblem.Job job : problem.jobs()) {
                if (unassigned.contains(job.id()) && job.hasWindow()) {
                    second.add(job.withoutWindow());
                    relaxed.add(job.id());
                } else {
                    second.add(job);
                }
            }
            if (!relaxed.isEmpty()) {
                best = search(problem, second, iterations);
                Set<String> stillUnassigned = idsOf(best.getUnassignedJobs());
                relaxed.removeIf(stillUnassigned::contains);
            }
        }

        long elapsed = (System.nanoTime() - started) / 1_000_000;
        return new VrpSolution(ALGORITHM, routesOf(problem, best), sortedIds(problem, best.getUnassignedJobs()),
                relaxed, iterations.get(), elapsed);
    }

    private static VehicleRoutingProblemSolution search(VrpProblem problem, List<VrpProblem.Job> jobs,
            AtomicInteger iterations) {
        VrpProblem.Settings settings = problem.settings();
        Location[] locations = new Location[problem.size()];
        for (int index = 0; index < locations.length; index++) {
            locations[index] = Location.Builder.newInstance().setIndex(index).setId("L" + index).build();
        }

        FastVehicleRoutingTransportCostsMatrix.Builder costs =
                FastVehicleRoutingTransportCostsMatrix.Builder.newInstance(problem.size(), false);
        for (int from = 0; from < problem.size(); from++) {
            for (int to = 0; to < problem.size(); to++) {
                double km = from == to ? 0 : problem.distanceKm()[from][to];
                double minutes = from == to ? 0 : problem.travelMinutes()[from][to];
                costs.addTransportTimeAndDistance(from, to, minutes, km);
            }
        }

        VehicleRoutingProblem.Builder builder = VehicleRoutingProblem.Builder.newInstance()
                .setFleetSize(VehicleRoutingProblem.FleetSize.FINITE)
                .setRoutingCost(costs.build());

        boolean large = jobs.size() >= LARGE_PROBLEM_JOBS;
        for (VrpProblem.Vehicle vehicle : problem.vehicles()) {
            // On a large day, vehicles with the same capacity share one jsprit type, so a vehicle
            // switch weighs one candidate per kind of truck instead of one per truck.
            String typeId = large ? "type-" + java.util.Arrays.toString(vehicle.capacity()) : "type-" + vehicle.id();
            VehicleTypeImpl.Builder type = VehicleTypeImpl.Builder.newInstance(typeId)
                    .setCostPerDistance(1.0)
                    .setCostPerTransportTime(COST_PER_MINUTE)
                    .setCostPerWaitingTime(0)
                    .setCostPerServiceTime(0)
                    .setFixedCost(settings.vehicleFixedCostKm());
            for (int dimension = 0; dimension < vehicle.capacity().length; dimension++) {
                type.addCapacityDimension(dimension, vehicle.capacity()[dimension]);
            }
            builder.addVehicle(VehicleImpl.Builder.newInstance(vehicle.id())
                    .setType(type.build())
                    .setStartLocation(locations[vehicle.startIn(problem)])
                    .setReturnToDepot(false)
                    .setEarliestStart(vehicle.earliestStart())
                    .setLatestArrival(vehicle.latestEnd())
                    .addAllSkills(vehicle.skills())
                    .build());
        }

        for (VrpProblem.Job job : jobs) {
            Service.Builder<Service> service = Service.Builder.newInstance(job.id())
                    .setLocation(locations[job.locationIndex()])
                    .setServiceTime(job.serviceMinutes());
            for (int dimension = 0; dimension < job.demand().length; dimension++) {
                service.addSizeDimension(dimension, job.demand()[dimension]);
            }
            if (job.hasWindow()) {
                double start = job.windowStart() == null ? 0 : job.windowStart();
                double end = job.windowEnd() == null ? Double.MAX_VALUE : job.windowEnd();
                service.addTimeWindow(start, Math.max(start, end));
            }
            if (!job.requiredSkills().isEmpty()) {
                service.addAllRequiredSkills(job.requiredSkills());
            }
            builder.addJob(service.build());
        }

        VehicleRoutingProblem vrp = builder.build();
        Jsprit.Builder configured = Jsprit.Builder.newInstance(vrp)
                .setRandom(new Random(settings.seed()))
                .setProperty(Jsprit.Parameter.THREADS, "1");
        if (jobs.size() >= LARGE_PROBLEM_JOBS) {
            // ADR-034 scale addendum: the default regret construction re-scores every unassigned
            // job after each insertion - about 70 s for 800 stops before the first iteration, and
            // the time limit does not bound construction. Fast regret updates the scores
            // incrementally (the same insertions, ~12 s at 800 stops), and the spatial filter
            // tries a job only against the routes near it. Small problems keep the defaults, so
            // every answer proven on them is unchanged.
            configured.setProperty(Jsprit.Parameter.FAST_REGRET, "true");
            configured.setProperty(Jsprit.Parameter.SPATIAL_FILTER, "true");
        }
        VehicleRoutingAlgorithm algorithm = configured.buildAlgorithm();
        algorithm.setMaxIterations(settings.maxIterations());
        algorithm.addTerminationCriterion(
                new IterationWithoutImprovementTermination(settings.maxIterationsWithoutImprovement()));
        TimeTermination ceiling = new TimeTermination(settings.timeLimit().toMillis());
        algorithm.addTerminationCriterion(ceiling);
        algorithm.addListener(ceiling);
        algorithm.addListener((IterationEndsListener) (iteration, ignoredProblem, ignoredSolutions) ->
                iterations.incrementAndGet());

        return Solutions.bestOf(algorithm.searchSolutions());
    }

    /** Routes in the problem's vehicle order, so two identical problems list them identically. */
    private static List<VrpSolution.Route> routesOf(VrpProblem problem, VehicleRoutingProblemSolution solution) {
        Map<String, Integer> rank = new HashMap<>();
        for (int index = 0; index < problem.vehicles().size(); index++) {
            rank.put(problem.vehicles().get(index).id(), index);
        }
        List<VrpSolution.Route> routes = new ArrayList<>();
        solution.getRoutes().stream()
                .filter(route -> !route.isEmpty())
                .sorted(Comparator.comparingInt((VehicleRoute route) ->
                        rank.getOrDefault(route.getVehicle().getId(), Integer.MAX_VALUE)))
                .forEach(route -> {
                    List<String> jobIds = new ArrayList<>();
                    for (TourActivity activity : route.getActivities()) {
                        if (activity instanceof TourActivity.JobActivity jobActivity) {
                            jobIds.add(jobActivity.getJob().getId());
                        }
                    }
                    routes.add(new VrpSolution.Route(route.getVehicle().getId(), jobIds));
                });
        return routes;
    }

    private static Set<String> idsOf(java.util.Collection<Job> jobs) {
        Set<String> ids = new HashSet<>();
        jobs.forEach(job -> ids.add(job.getId()));
        return ids;
    }

    /** Unassigned ids in the problem's job order rather than jsprit's set order. */
    private static List<String> sortedIds(VrpProblem problem, java.util.Collection<Job> jobs) {
        Set<String> ids = idsOf(jobs);
        LinkedHashSet<String> ordered = new LinkedHashSet<>();
        problem.jobs().forEach(job -> {
            if (ids.contains(job.id())) {
                ordered.add(job.id());
            }
        });
        return List.copyOf(ordered);
    }
}
