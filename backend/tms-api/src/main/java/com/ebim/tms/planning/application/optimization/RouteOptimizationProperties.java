package com.ebim.tms.planning.application.optimization;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.context.annotation.Configuration;

/**
 * How hard the route optimiser searches (ADR-034). Every value has a default, so a deployment that
 * configures nothing still optimises; each is overridable per deployment through the usual relaxed
 * binding ({@code TMS_PLANNING_OPTIMIZATION_TIME_LIMIT=20s}, ...).
 *
 * @param maxIterations                  the deterministic bound on one search
 * @param maxIterationsWithoutImprovement stop once the search has stalled this long
 * @param timeLimit                      wall-clock ceiling on one search of up to 100 jobs (default
 *                                       10 s). A ceiling, not the normal way a search ends - see
 *                                       {@link VrpProblem.Settings#timeLimit()}
 * @param seed                           the random seed; fixed, so the same day plans the same way
 * @param vehicleFixedCostKm             kilometre-equivalent cost of opening one more vehicle
 * @param timeLimitPerHundredJobs        added to the ceiling for every hundred jobs beyond the first
 *                                       hundred (ADR-034 scale addendum; default 2 s), so a large
 *                                       day is not cut off at a small day's budget
 * @param maxTimeLimit                   the ceiling the scaling never passes (default 30 s)
 * @param partitionFromJobs              from this many jobs a day is split into zones solved side by
 *                                       side ({@link PartitionedRouteSequenceOptimizer}; default 300)
 * @param jobsPerPartition               the size a zone aims for (default 200)
 * @param parallelism                    zones solved at once; 0 (default) = min(4, processors)
 */
@ConfigurationProperties(prefix = "tms.planning.optimization")
public record RouteOptimizationProperties(
        Integer maxIterations,
        Integer maxIterationsWithoutImprovement,
        Duration timeLimit,
        Long seed,
        Double vehicleFixedCostKm,
        Duration timeLimitPerHundredJobs,
        Duration maxTimeLimit,
        Integer partitionFromJobs,
        Integer jobsPerPartition,
        Integer parallelism) {

    public static final Duration DEFAULT_TIME_LIMIT_PER_HUNDRED_JOBS = Duration.ofSeconds(2);
    public static final Duration DEFAULT_MAX_TIME_LIMIT = Duration.ofSeconds(30);
    public static final int DEFAULT_PARTITION_FROM_JOBS = 300;
    public static final int DEFAULT_JOBS_PER_PARTITION = 200;

    @ConstructorBinding
    public RouteOptimizationProperties {
        VrpProblem.Settings defaults = VrpProblem.Settings.DEFAULT;
        maxIterations = maxIterations == null || maxIterations <= 0 ? defaults.maxIterations() : maxIterations;
        maxIterationsWithoutImprovement = maxIterationsWithoutImprovement == null
                || maxIterationsWithoutImprovement <= 0
                ? defaults.maxIterationsWithoutImprovement() : maxIterationsWithoutImprovement;
        timeLimit = positive(timeLimit, defaults.timeLimit());
        seed = seed == null ? defaults.seed() : seed;
        vehicleFixedCostKm = vehicleFixedCostKm == null || vehicleFixedCostKm < 0
                ? defaults.vehicleFixedCostKm() : vehicleFixedCostKm;
        timeLimitPerHundredJobs = timeLimitPerHundredJobs == null || timeLimitPerHundredJobs.isNegative()
                ? DEFAULT_TIME_LIMIT_PER_HUNDRED_JOBS : timeLimitPerHundredJobs;
        maxTimeLimit = positive(maxTimeLimit, DEFAULT_MAX_TIME_LIMIT);
        if (maxTimeLimit.compareTo(timeLimit) < 0) {
            maxTimeLimit = timeLimit;
        }
        partitionFromJobs = partitionFromJobs == null || partitionFromJobs <= 0
                ? DEFAULT_PARTITION_FROM_JOBS : partitionFromJobs;
        jobsPerPartition = jobsPerPartition == null || jobsPerPartition <= 0
                ? DEFAULT_JOBS_PER_PARTITION : jobsPerPartition;
        parallelism = parallelism == null || parallelism <= 0
                ? Math.min(4, Runtime.getRuntime().availableProcessors()) : parallelism;
    }

    /** The pre-scale shape: search bounds only, every scale setting at its default. */
    public RouteOptimizationProperties(Integer maxIterations, Integer maxIterationsWithoutImprovement,
            Duration timeLimit, Long seed, Double vehicleFixedCostKm) {
        this(maxIterations, maxIterationsWithoutImprovement, timeLimit, seed, vehicleFixedCostKm, null, null, null,
                null, null);
    }

    /** Everything defaulted - what a test without a Spring context uses. */
    public static RouteOptimizationProperties defaults() {
        return new RouteOptimizationProperties(null, null, null, null, null);
    }

    /** The search settings for a small problem; windows are always relaxable (JOB 05's rule). */
    public VrpProblem.Settings settings() {
        return new VrpProblem.Settings(maxIterations, maxIterationsWithoutImprovement, timeLimit, seed,
                vehicleFixedCostKm, true);
    }

    /**
     * The search settings for a problem of {@code jobs} jobs: the ceiling grows by
     * {@link #timeLimitPerHundredJobs} per hundred jobs beyond the first hundred, up to
     * {@link #maxTimeLimit}. 100 stops 10 s, 300 stops 14 s, 500 stops 18 s, 800 stops 24 s with the
     * defaults.
     */
    public VrpProblem.Settings settingsFor(int jobs) {
        return settings().withTimeLimit(timeLimitFor(jobs));
    }

    public Duration timeLimitFor(int jobs) {
        long extraHundreds = Math.max(0, (long) Math.ceil((jobs - 100) / 100.0));
        Duration scaled = timeLimit.plus(timeLimitPerHundredJobs.multipliedBy(extraHundreds));
        return scaled.compareTo(maxTimeLimit) > 0 ? maxTimeLimit : scaled;
    }

    private static Duration positive(Duration configured, Duration fallback) {
        return configured == null || configured.isNegative() || configured.isZero() ? fallback : configured;
    }

    /** Registers the properties. A nested class so the whole feature's configuration is one file. */
    @Configuration
    @EnableConfigurationProperties(RouteOptimizationProperties.class)
    public static class Registration {
    }
}
