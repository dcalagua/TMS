package com.ebim.tms.planning.application.optimization;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * How hard the route optimiser searches (ADR-034). Every value has a default, so a deployment that
 * configures nothing still optimises; each is overridable per deployment through the usual relaxed
 * binding ({@code TMS_PLANNING_OPTIMIZATION_TIME_LIMIT=20s}, ...).
 *
 * @param maxIterations                  the deterministic bound on one search
 * @param maxIterationsWithoutImprovement stop once the search has stalled this long
 * @param timeLimit                      wall-clock ceiling on one search (default 10 s). A ceiling,
 *                                       not the normal way a search ends - see
 *                                       {@link VrpProblem.Settings#timeLimit()}
 * @param seed                           the random seed; fixed, so the same day plans the same way
 * @param vehicleFixedCostKm             kilometre-equivalent cost of opening one more vehicle
 */
@ConfigurationProperties(prefix = "tms.planning.optimization")
public record RouteOptimizationProperties(
        Integer maxIterations,
        Integer maxIterationsWithoutImprovement,
        Duration timeLimit,
        Long seed,
        Double vehicleFixedCostKm) {

    public RouteOptimizationProperties {
        VrpProblem.Settings defaults = VrpProblem.Settings.DEFAULT;
        maxIterations = maxIterations == null || maxIterations <= 0 ? defaults.maxIterations() : maxIterations;
        maxIterationsWithoutImprovement = maxIterationsWithoutImprovement == null
                || maxIterationsWithoutImprovement <= 0
                ? defaults.maxIterationsWithoutImprovement() : maxIterationsWithoutImprovement;
        timeLimit = timeLimit == null || timeLimit.isNegative() || timeLimit.isZero()
                ? defaults.timeLimit() : timeLimit;
        seed = seed == null ? defaults.seed() : seed;
        vehicleFixedCostKm = vehicleFixedCostKm == null || vehicleFixedCostKm < 0
                ? defaults.vehicleFixedCostKm() : vehicleFixedCostKm;
    }

    /** Everything defaulted - what a test without a Spring context uses. */
    public static RouteOptimizationProperties defaults() {
        return new RouteOptimizationProperties(null, null, null, null, null);
    }

    /** The search settings for one problem; windows are always relaxable (JOB 05's rule). */
    public VrpProblem.Settings settings() {
        return new VrpProblem.Settings(maxIterations, maxIterationsWithoutImprovement, timeLimit, seed,
                vehicleFixedCostKm, true);
    }

    /** Registers the properties. A nested class so the whole feature's configuration is one file. */
    @Configuration
    @EnableConfigurationProperties(RouteOptimizationProperties.class)
    public static class Registration {
    }
}
