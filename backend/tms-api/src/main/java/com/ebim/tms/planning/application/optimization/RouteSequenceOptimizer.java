package com.ebim.tms.planning.application.optimization;

/**
 * Chooses which vehicle visits which job and in what order (ADR-031).
 *
 * <p>The port the rest of the product sees. Single-trip resequencing
 * ({@code TripSequenceOptimizationService}) asks it with one vehicle; multi-vehicle planning
 * ({@code OptimizedVrpPlanningEngine}) asks it with the day's fleet. Neither knows which solver
 * answers: today it is jsprit ({@code JspritRouteSequenceOptimizer}), and an OR-Tools or vendor
 * implementation would be one more class behind this interface, exactly as {@code RoutingPort}
 * (ADR-010) and {@code TrackingProviderPort} (ADR-007) were written to allow.
 *
 * <p><b>Distances are an input, never fetched.</b> A {@link VrpProblem} carries its matrix,
 * resolved from {@code RoutingPort} by the caller, so an optimiser touches no repository and no
 * network - the same purity {@code PlanningEngine} demands - and gets better on its own the day a
 * road provider is configured behind the routing port.
 *
 * <p><b>Proposes, never applies.</b> A solution is a suggestion a person reviews; nothing here
 * writes a trip.
 */
public interface RouteSequenceOptimizer {

    /** A stable name for the algorithm, recorded on every proposal it produces. */
    String algorithm();

    /**
     * Solves one problem. Deterministic for a given problem and {@link VrpProblem.Settings#seed()}
     * as long as the iteration bound, not the time bound, ends the search - which is how tests run.
     * Never throws for a problem it cannot fully solve: what it could not place is returned in
     * {@link VrpSolution#unassignedJobIds()}.
     */
    VrpSolution solve(VrpProblem problem);
}
