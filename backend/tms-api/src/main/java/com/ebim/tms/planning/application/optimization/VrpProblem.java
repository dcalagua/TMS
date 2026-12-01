package com.ebim.tms.planning.application.optimization;

import java.time.Duration;
import java.util.List;
import java.util.Set;

/**
 * A vehicle routing problem with time windows and capacities, in the optimiser's own vocabulary
 * (ADR-034).
 *
 * <p>Deliberately free of TMS types: locations are indexes into {@link #distanceKm} and
 * {@link #travelMinutes}, times are minutes since midnight of the planning date, and capacities
 * are integer units the caller has already scaled (kilograms, litres, ...). Translating orders,
 * stops and vehicles into this shape is the caller's job, which is what keeps the solver
 * replaceable.
 *
 * @param depotIndex    where every vehicle starts. Routes are open: nobody models the return leg,
 *                      matching {@code TripRouteMetrics}, which also stops at the last stop
 * @param distanceKm    {@code [from][to]} kilometres; an unknown leg is zero, as in {@code TravelMatrix}
 * @param travelMinutes {@code [from][to]} driving minutes
 * @param vehicles      the fleet, in the order ties are broken
 * @param jobs          what has to be visited
 * @param settings      search bounds
 */
public record VrpProblem(
        int depotIndex,
        double[][] distanceKm,
        double[][] travelMinutes,
        List<Vehicle> vehicles,
        List<Job> jobs,
        Settings settings) {

    public VrpProblem {
        vehicles = List.copyOf(vehicles);
        jobs = List.copyOf(jobs);
        settings = settings == null ? Settings.DEFAULT : settings;
        if (distanceKm.length != travelMinutes.length) {
            throw new IllegalArgumentException("distance and time matrices must have the same size");
        }
    }

    public int size() {
        return distanceKm.length;
    }

    /**
     * One vehicle.
     *
     * @param id             the caller's identifier, echoed back on its route
     * @param capacity       one integer per dimension, in the same order as every {@link Job#demand()};
     *                       {@link Integer#MAX_VALUE} for a dimension the vehicle does not limit
     * @param earliestStart  minute of the day the vehicle may leave the depot
     * @param latestEnd      minute of the day the last service must have finished by
     *                       ({@code Double.MAX_VALUE} for none) - the shift (JOB 05)
     * @param skills         what this vehicle can do; a job lists the skills it needs
     * @param startIndex     the depot this vehicle leaves from, or null for {@link #depotIndex()}.
     *                       Multi-depot (ADR-034 scale addendum): a company with two warehouses
     *                       plans one fleet out of both
     */
    public record Vehicle(String id, int[] capacity, double earliestStart, double latestEnd, Set<String> skills,
            Integer startIndex) {

        public Vehicle {
            skills = skills == null ? Set.of() : Set.copyOf(skills);
        }

        /** A vehicle leaving from the problem's depot - the single-depot shape. */
        public Vehicle(String id, int[] capacity, double earliestStart, double latestEnd, Set<String> skills) {
            this(id, capacity, earliestStart, latestEnd, skills, null);
        }

        /** Where this vehicle starts in {@code problem}. */
        public int startIn(VrpProblem problem) {
            return startIndex == null ? problem.depotIndex() : startIndex;
        }
    }

    /**
     * One visit.
     *
     * @param id             the caller's identifier, echoed back in the route
     * @param locationIndex  where it happens
     * @param demand         one integer per dimension, same order as {@link Vehicle#capacity()}
     * @param serviceMinutes how long the vehicle stays
     * @param windowStart    earliest minute of the day service may start, or null for none
     * @param windowEnd      latest minute of the day service may start, or null for none
     * @param requiredSkills skills a vehicle needs to take it
     */
    public record Job(String id, int locationIndex, int[] demand, double serviceMinutes, Double windowStart,
            Double windowEnd, Set<String> requiredSkills) {

        public Job {
            requiredSkills = requiredSkills == null ? Set.of() : Set.copyOf(requiredSkills);
        }

        public boolean hasWindow() {
            return windowStart != null || windowEnd != null;
        }

        /** The same job with its window removed - what the relaxed second pass plans. */
        public Job withoutWindow() {
            return new Job(id, locationIndex, demand, serviceMinutes, null, null, requiredSkills);
        }
    }

    /**
     * How long, and how, to search.
     *
     * @param maxIterations         the deterministic bound: the same problem and seed with the same
     *                              iteration count produce the same answer on any machine
     * @param maxIterationsWithoutImprovement stop early once the search has stalled this long
     * @param timeLimit             a safety ceiling for a large day; when it, rather than the
     *                              iteration bound, ends the search the answer depends on the
     *                              machine's speed - acceptable in production, never in a test
     * @param seed                  the random seed
     * @param vehicleFixedCostKm    what opening one more vehicle costs, in kilometre-equivalents -
     *                              keeps a day from being spread over every free truck to save a
     *                              few kilometres
     * @param relaxWindows          plan a job whose window cannot be met anyway, late, rather than
     *                              leave it unplanned (the window is counted, not refused - JOB 05)
     */
    public record Settings(int maxIterations, int maxIterationsWithoutImprovement, Duration timeLimit, long seed,
            double vehicleFixedCostKm, boolean relaxWindows) {

        public static final Settings DEFAULT = new Settings(2000, 300, Duration.ofSeconds(10), 4711L, 50.0, true);

        public Settings {
            maxIterations = Math.max(1, maxIterations);
            maxIterationsWithoutImprovement = Math.max(1, maxIterationsWithoutImprovement);
            timeLimit = timeLimit == null || timeLimit.isNegative() || timeLimit.isZero()
                    ? Duration.ofSeconds(10) : timeLimit;
        }

        /** The same search with another wall-clock ceiling - what a bounded caller (the fleet simulator) asks for. */
        public Settings withTimeLimit(Duration ceiling) {
            return new Settings(maxIterations, maxIterationsWithoutImprovement, ceiling, seed, vehicleFixedCostKm,
                    relaxWindows);
        }
    }

    /** The same distances and settings with another fleet and other jobs - one part of a partitioned problem. */
    public VrpProblem restrictedTo(List<Vehicle> someVehicles, List<Job> someJobs) {
        return new VrpProblem(depotIndex, distanceKm, travelMinutes, someVehicles, someJobs, settings);
    }
}
