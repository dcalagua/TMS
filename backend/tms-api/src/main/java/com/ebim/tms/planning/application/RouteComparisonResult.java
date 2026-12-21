package com.ebim.tms.planning.application;

import java.math.BigDecimal;
import java.util.List;

/**
 * The competitor's plan and EBIM's plan for the same stops, measured with one ruler
 * ({@link ProposalMeter}: open routes from the depot, driving plus service minutes, late = reaching a
 * stop after its window closes).
 *
 * @param distanceEstimated true when any leg was the local straight-line estimate rather than a road
 *                          measurement - the same flag a planning proposal carries
 * @param capacitySource    where the vehicles' capacities came from
 */
public record RouteComparisonResult(Side baseline, Side ebim, boolean distanceEstimated,
        CapacitySource capacitySource, String engine, long optimisationMillis) {

    /** Where the vehicles' capacities came from. */
    public enum CapacitySource {
        FILE,
        /** The file has none: every vehicle takes the heaviest route it already carries. */
        LARGEST_ROUTE_LOAD,
        NONE
    }

    /** One plan, totals and routes. */
    public record Side(int vehiclesUsed, int stops, int unplannedStops, BigDecimal totalKm, long totalMinutes,
            int lateStops, BigDecimal averageUtilisationPercent, BigDecimal reportedKm, List<Route> routes) {

        public Side {
            routes = List.copyOf(routes);
        }
    }

    /**
     * One route of a plan.
     *
     * @param path depot first, then every stop in sequence, as [latitude, longitude] pairs
     */
    public record Route(String routeId, String vehicleLabel, int stops, BigDecimal km, long minutes, int lateStops,
            BigDecimal loadKg, BigDecimal utilisationPercent, BigDecimal reportedKm, List<String> stopKeys,
            List<BigDecimal[]> path) {

        public Route {
            stopKeys = List.copyOf(stopKeys);
            path = List.copyOf(path);
        }
    }
}
