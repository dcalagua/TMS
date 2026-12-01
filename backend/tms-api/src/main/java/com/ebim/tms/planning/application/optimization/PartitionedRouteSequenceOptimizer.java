package com.ebim.tms.planning.application.optimization;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A large day split into regions solved side by side (ADR-034 scale addendum).
 *
 * <p><b>Why.</b> One jsprit search over 800 stops spends most of its time constructing a first
 * solution and then gets few iterations inside any reasonable time limit. jsprit's own
 * multi-threading was measured and rejected: with {@code THREADS > 1} the same seed gives a
 * different plan on every run, and a planner who presses "plan" twice must get the same answer.
 * Splitting the day instead keeps every search single-threaded and seeded - so the whole answer is
 * as deterministic as the iteration bound makes it - while the regions run in parallel on a small
 * fixed pool.
 *
 * <p><b>How the day is split</b> - deterministic, and using nothing but the problem's own matrix,
 * so the port stays free of coordinates and TMS types:
 *
 * <ol>
 *   <li><b>By depot.</b> With vehicles starting at more than one depot, each job first goes to its
 *       nearest depot, and each depot's region gets that depot's vehicles only.</li>
 *   <li><b>By zone within a depot.</b> {@code k} seeds by farthest-first traversal from the depot,
 *       then every job to its nearest seed with a balance cap (15 % over an even share), then three
 *       rounds of moving each seed to its region's medoid and re-assigning. Compact, balanced
 *       regions - the "zones" a planner would draw by hand.</li>
 *   <li><b>The fleet across the zones</b> in proportion to what each zone needs - the larger of its
 *       share of the demand and its share of the stops - by largest remainder, at least one vehicle
 *       each, handing the vehicles out in the problem's order so every zone gets a mix of sizes.</li>
 *   <li><b>A last pass</b> gives whatever a zone could not place to the vehicles no zone used.</li>
 * </ol>
 *
 * <p>The cost is the boundary: two stops either side of a zone line cannot share a truck. The
 * benchmark in the ADR addendum measures it against solving the whole day at once.
 *
 * <p>Below {@code partitionFromJobs} the delegate solves the problem whole, so every small-problem
 * behaviour (single-trip resequencing, en-route insertion, the tests) is untouched.
 */
public final class PartitionedRouteSequenceOptimizer implements RouteSequenceOptimizer, AutoCloseable {

    private static final double BALANCE_SLACK = 1.15;
    private static final int MEDOID_ROUNDS = 3;

    private final RouteSequenceOptimizer delegate;
    private final int partitionFromJobs;
    private final int jobsPerPartition;
    private final ExecutorService pool;

    public PartitionedRouteSequenceOptimizer(RouteSequenceOptimizer delegate, int partitionFromJobs,
            int jobsPerPartition, int parallelism) {
        this.delegate = delegate;
        this.partitionFromJobs = Math.max(2, partitionFromJobs);
        this.jobsPerPartition = Math.max(1, jobsPerPartition);
        AtomicInteger counter = new AtomicInteger();
        this.pool = Executors.newFixedThreadPool(Math.max(1, parallelism), runnable -> {
            Thread thread = new Thread(runnable, "vrp-partition-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    @Override
    public String algorithm() {
        return delegate.algorithm();
    }

    @Override
    public VrpSolution solve(VrpProblem problem) {
        int jobs = problem.jobs().size();
        int parts = Math.min(problem.vehicles().size(), (int) Math.ceil((double) jobs / jobsPerPartition));
        if (jobs < partitionFromJobs || parts < 2) {
            return delegate.solve(problem);
        }
        long started = System.nanoTime();
        List<VrpProblem> regions = partition(problem, parts);

        List<Future<VrpSolution>> running = new ArrayList<>();
        for (VrpProblem region : regions) {
            running.add(pool.submit(() -> delegate.solve(region)));
        }
        List<VrpSolution> solved = new ArrayList<>();
        for (Future<VrpSolution> future : running) {
            solved.add(await(future));
        }

        Map<String, VrpSolution.Route> routeByVehicle = new HashMap<>();
        Set<String> leftover = new LinkedHashSet<>();
        Set<String> relaxed = new LinkedHashSet<>();
        int iterations = 0;
        for (VrpSolution solution : solved) {
            solution.routes().forEach(route -> routeByVehicle.put(route.vehicleId(), route));
            leftover.addAll(solution.unassignedJobIds());
            relaxed.addAll(solution.relaxedJobIds());
            iterations += solution.iterations();
        }

        List<String> unassigned = new ArrayList<>();
        if (!leftover.isEmpty()) {
            List<VrpProblem.Vehicle> idle = problem.vehicles().stream()
                    .filter(vehicle -> !routeByVehicle.containsKey(vehicle.id())).toList();
            List<VrpProblem.Job> rest = problem.jobs().stream().filter(job -> leftover.contains(job.id())).toList();
            if (idle.isEmpty()) {
                unassigned.addAll(rest.stream().map(VrpProblem.Job::id).toList());
            } else {
                VrpSolution last = delegate.solve(problem.restrictedTo(idle, rest));
                last.routes().forEach(route -> routeByVehicle.put(route.vehicleId(), route));
                unassigned.addAll(last.unassignedJobIds());
                relaxed.addAll(last.relaxedJobIds());
                iterations += last.iterations();
            }
        }

        // Routes in the problem's vehicle order, unassigned in its job order: the same shape the
        // delegate returns, so a caller cannot tell a split day from a whole one by its layout.
        List<VrpSolution.Route> routes = new ArrayList<>();
        for (VrpProblem.Vehicle vehicle : problem.vehicles()) {
            VrpSolution.Route route = routeByVehicle.get(vehicle.id());
            if (route != null) {
                routes.add(route);
            }
        }
        Set<String> unassignedSet = new HashSet<>(unassigned);
        List<String> orderedUnassigned = problem.jobs().stream().map(VrpProblem.Job::id)
                .filter(unassignedSet::contains).toList();
        relaxed.removeAll(unassignedSet);
        return new VrpSolution(delegate.algorithm(), routes, orderedUnassigned, List.copyOf(relaxed), iterations,
                (System.nanoTime() - started) / 1_000_000);
    }

    private static VrpSolution await(Future<VrpSolution> future) {
        try {
            return future.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("route optimisation was interrupted", interrupted);
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException("route optimisation failed", cause);
        }
    }

    @Override
    public void close() {
        pool.shutdownNow();
    }

    // --- the split ----------------------------------------------------------------------------

    /** The problem cut into at most {@code parts} regions, each with its own jobs and vehicles. */
    static List<VrpProblem> partition(VrpProblem problem, int parts) {
        // 1. By depot: the distinct starts, in vehicle order.
        Map<Integer, List<VrpProblem.Vehicle>> vehiclesByDepot = new LinkedHashMap<>();
        for (VrpProblem.Vehicle vehicle : problem.vehicles()) {
            vehiclesByDepot.computeIfAbsent(vehicle.startIn(problem), ignored -> new ArrayList<>()).add(vehicle);
        }
        Map<Integer, List<VrpProblem.Job>> jobsByDepot = new LinkedHashMap<>();
        vehiclesByDepot.keySet().forEach(depot -> jobsByDepot.put(depot, new ArrayList<>()));
        for (VrpProblem.Job job : problem.jobs()) {
            int nearest = -1;
            double best = Double.MAX_VALUE;
            for (int depot : vehiclesByDepot.keySet()) {
                double km = problem.distanceKm()[depot][job.locationIndex()];
                if (km < best) {
                    best = km;
                    nearest = depot;
                }
            }
            jobsByDepot.get(nearest).add(job);
        }

        List<VrpProblem> regions = new ArrayList<>();
        int total = problem.jobs().size();
        for (Map.Entry<Integer, List<VrpProblem.Job>> entry : jobsByDepot.entrySet()) {
            List<VrpProblem.Job> jobs = entry.getValue();
            List<VrpProblem.Vehicle> fleet = vehiclesByDepot.get(entry.getKey());
            if (jobs.isEmpty()) {
                continue;
            }
            int k = Math.max(1, Math.min(Math.min(fleet.size(), jobs.size()),
                    Math.round((float) parts * jobs.size() / total)));
            List<List<VrpProblem.Job>> zones = k == 1 ? List.of(jobs) : zones(problem, entry.getKey(), jobs, k);
            List<List<VrpProblem.Vehicle>> fleets = shareFleet(problem, zones, fleet);
            for (int zone = 0; zone < zones.size(); zone++) {
                if (!zones.get(zone).isEmpty()) {
                    regions.add(problem.restrictedTo(fleets.get(zone), zones.get(zone)));
                }
            }
        }
        return regions;
    }

    /** {@code k} compact, balanced zones of {@code jobs} around {@code depot}. */
    private static List<List<VrpProblem.Job>> zones(VrpProblem problem, int depot, List<VrpProblem.Job> jobs, int k) {
        // Seeds by farthest-first traversal, starting from the depot itself.
        List<Integer> seeds = new ArrayList<>();
        double[] nearestSeedKm = new double[jobs.size()];
        Arrays.fill(nearestSeedKm, Double.MAX_VALUE);
        int previous = depot;
        for (int round = 0; round < k; round++) {
            int farthest = -1;
            double farthestKm = -1;
            for (int index = 0; index < jobs.size(); index++) {
                double km = symmetricKm(problem, previous, jobs.get(index).locationIndex());
                nearestSeedKm[index] = round == 0 ? km : Math.min(nearestSeedKm[index], km);
                if (nearestSeedKm[index] > farthestKm) {
                    farthestKm = nearestSeedKm[index];
                    farthest = index;
                }
            }
            previous = jobs.get(farthest).locationIndex();
            seeds.add(previous);
            nearestSeedKm[farthest] = 0;
        }

        int cap = (int) Math.ceil(BALANCE_SLACK * jobs.size() / k);
        List<List<VrpProblem.Job>> zones = assign(problem, jobs, seeds, cap);
        for (int round = 0; round < MEDOID_ROUNDS; round++) {
            List<Integer> medoids = new ArrayList<>();
            for (int zone = 0; zone < zones.size(); zone++) {
                medoids.add(zones.get(zone).isEmpty() ? seeds.get(zone) : medoid(problem, zones.get(zone)));
            }
            if (medoids.equals(seeds)) {
                break;
            }
            seeds = medoids;
            zones = assign(problem, jobs, seeds, cap);
        }
        return zones;
    }

    /**
     * Every job to its nearest seed that still has room. Jobs that care most - the largest gap
     * between their best and second-best seed - choose first, so the cap pushes out the jobs that
     * sit on a boundary anyway. Ties fall to the job's position, so the answer is reproducible.
     */
    private static List<List<VrpProblem.Job>> assign(VrpProblem problem, List<VrpProblem.Job> jobs,
            List<Integer> seeds, int cap) {
        int k = seeds.size();
        double[][] km = new double[jobs.size()][k];
        Integer[] order = new Integer[jobs.size()];
        double[] regret = new double[jobs.size()];
        for (int index = 0; index < jobs.size(); index++) {
            order[index] = index;
            double best = Double.MAX_VALUE;
            double second = Double.MAX_VALUE;
            for (int seed = 0; seed < k; seed++) {
                km[index][seed] = symmetricKm(problem, seeds.get(seed), jobs.get(index).locationIndex());
                if (km[index][seed] < best) {
                    second = best;
                    best = km[index][seed];
                } else if (km[index][seed] < second) {
                    second = km[index][seed];
                }
            }
            regret[index] = second - best;
        }
        Arrays.sort(order, Comparator.comparingDouble((Integer index) -> -regret[index]).thenComparingInt(i -> i));

        List<TreeSet<Integer>> members = new ArrayList<>();
        for (int seed = 0; seed < k; seed++) {
            members.add(new TreeSet<>());
        }
        for (int index : order) {
            int chosen = -1;
            for (int seed = 0; seed < k; seed++) {
                if (members.get(seed).size() < cap && (chosen < 0 || km[index][seed] < km[index][chosen])) {
                    chosen = seed;
                }
            }
            members.get(chosen).add(index);
        }
        List<List<VrpProblem.Job>> zones = new ArrayList<>();
        for (TreeSet<Integer> zone : members) {
            zones.add(zone.stream().map(jobs::get).toList());
        }
        return zones;
    }

    /** The job location of {@code zone} with the least total distance to the others. */
    private static int medoid(VrpProblem problem, List<VrpProblem.Job> zone) {
        int best = zone.get(0).locationIndex();
        double bestSum = Double.MAX_VALUE;
        for (VrpProblem.Job candidate : zone) {
            double sum = 0;
            for (VrpProblem.Job other : zone) {
                sum += symmetricKm(problem, candidate.locationIndex(), other.locationIndex());
                if (sum >= bestSum) {
                    break;
                }
            }
            if (sum < bestSum) {
                bestSum = sum;
                best = candidate.locationIndex();
            }
        }
        return best;
    }

    /**
     * The fleet handed out across the zones in proportion to need. A zone's need is the larger of
     * its share of the stops (time is what runs out on a dense zone) and its share of the demand in
     * the scarcest dimension (capacity is what runs out on a heavy one).
     */
    private static List<List<VrpProblem.Vehicle>> shareFleet(VrpProblem problem, List<List<VrpProblem.Job>> zones,
            List<VrpProblem.Vehicle> fleet) {
        int k = zones.size();
        int dimensions = fleet.get(0).capacity().length;
        double[] fleetCapacity = new double[dimensions];
        for (VrpProblem.Vehicle vehicle : fleet) {
            for (int d = 0; d < dimensions; d++) {
                fleetCapacity[d] += Math.min(vehicle.capacity()[d], Integer.MAX_VALUE / 4);
            }
        }
        int totalJobs = zones.stream().mapToInt(List::size).sum();
        double[] need = new double[k];
        double needSum = 0;
        for (int zone = 0; zone < k; zone++) {
            double share = (double) zones.get(zone).size() / Math.max(1, totalJobs);
            for (int d = 0; d < dimensions; d++) {
                double demand = 0;
                for (VrpProblem.Job job : zones.get(zone)) {
                    demand += d < job.demand().length ? job.demand()[d] : 0;
                }
                if (fleetCapacity[d] > 0) {
                    share = Math.max(share, demand / fleetCapacity[d]);
                }
            }
            need[zone] = share;
            needSum += share;
        }

        // Largest remainder, at least one each.
        int vehicles = fleet.size();
        int[] target = new int[k];
        double[] remainder = new double[k];
        int given = 0;
        for (int zone = 0; zone < k; zone++) {
            double exact = needSum == 0 ? (double) vehicles / k : need[zone] / needSum * vehicles;
            target[zone] = Math.max(1, (int) Math.floor(exact));
            remainder[zone] = exact - Math.floor(exact);
            given += target[zone];
        }
        while (given < vehicles) {
            int best = 0;
            for (int zone = 1; zone < k; zone++) {
                if (remainder[zone] > remainder[best]) {
                    best = zone;
                }
            }
            target[best]++;
            remainder[best] = -1;
            given++;
        }
        while (given > vehicles) {
            int largest = 0;
            for (int zone = 1; zone < k; zone++) {
                if (target[zone] > target[largest]) {
                    largest = zone;
                }
            }
            target[largest]--;
            given--;
        }

        // Vehicles in the problem's order (heaviest first), each to the zone furthest below target.
        List<List<VrpProblem.Vehicle>> fleets = new ArrayList<>();
        for (int zone = 0; zone < k; zone++) {
            fleets.add(new ArrayList<>());
        }
        for (VrpProblem.Vehicle vehicle : fleet) {
            int chosen = -1;
            double deficit = Double.NEGATIVE_INFINITY;
            for (int zone = 0; zone < k; zone++) {
                if (fleets.get(zone).size() >= target[zone]) {
                    continue;
                }
                double missing = 1.0 - (double) fleets.get(zone).size() / target[zone];
                if (missing > deficit) {
                    deficit = missing;
                    chosen = zone;
                }
            }
            fleets.get(chosen < 0 ? 0 : chosen).add(vehicle);
        }
        return fleets;
    }

    private static double symmetricKm(VrpProblem problem, int from, int to) {
        return from == to ? 0 : (problem.distanceKm()[from][to] + problem.distanceKm()[to][from]) / 2;
    }
}
