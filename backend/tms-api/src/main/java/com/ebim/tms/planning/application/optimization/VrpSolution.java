package com.ebim.tms.planning.application.optimization;

import java.util.List;

/**
 * What a {@link RouteSequenceOptimizer} proposes (ADR-031).
 *
 * @param algorithm        {@link RouteSequenceOptimizer#algorithm()}, so a proposal can be traced
 * @param routes           one per vehicle actually used, in the problem's vehicle order
 * @param unassignedJobIds jobs no vehicle could take even with windows relaxed - capacity, skills
 *                         or the shift. Never silently dropped
 * @param relaxedJobIds    jobs that are on a route only because their window was relaxed: they
 *                         will arrive late, and the caller counts them as such
 * @param iterations       how many search iterations ran, for the record
 * @param elapsedMillis    wall-clock time the search took, for the record - never for a decision
 */
public record VrpSolution(String algorithm, List<Route> routes, List<String> unassignedJobIds,
        List<String> relaxedJobIds, int iterations, long elapsedMillis) {

    public VrpSolution {
        routes = List.copyOf(routes);
        unassignedJobIds = List.copyOf(unassignedJobIds);
        relaxedJobIds = List.copyOf(relaxedJobIds);
    }

    /** One vehicle's tour: its id and the job ids in visiting order. */
    public record Route(String vehicleId, List<String> jobIds) {

        public Route {
            jobIds = List.copyOf(jobIds);
        }
    }
}
