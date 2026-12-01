package com.ebim.tms.intelligence.application.drivin;

import java.math.BigDecimal;
import java.util.List;

/**
 * «Comparador Drivin vs EBIM»: the competitor's routes and EBIM's plan for the same stops, side by
 * side, on one ruler. Nothing of it is stored.
 *
 * @param distanceMode  {@code ROAD} when every leg was measured by the routing provider/cache,
 *                      {@code ESTIMATED} when any leg is the local straight-line estimate
 * @param depotSource   {@code REQUEST}, {@code FILE} or {@code CENTROID}
 * @param capacitySource {@code FILE}, {@code LARGEST_ROUTE_LOAD} or {@code NONE}
 */
public record DrivinComparisonView(
        String fileName,
        int rowsRead,
        List<MappingLine> mapping,
        List<String> headers,
        List<String> warnings,
        List<ExcludedStop> excludedStops,
        int geocodedStops,
        BigDecimal depotLatitude,
        BigDecimal depotLongitude,
        String depotSource,
        String distanceMode,
        String capacitySource,
        String engine,
        long optimisationMillis,
        BigDecimal costPerKm,
        BigDecimal co2KgPerKm,
        SideView drivin,
        SideView ebim,
        Savings savings) {

    public record MappingLine(String field, String column) {
    }

    public record ExcludedStop(int rowNumber, String routeId, String customer, String address) {
    }

    public record SideView(int vehiclesUsed, int stops, int unplannedStops, BigDecimal km, BigDecimal hours,
            long minutes, int lateStops, BigDecimal utilisationPercent, BigDecimal cost, BigDecimal co2Kg,
            BigDecimal reportedKm, List<RouteView> routes) {
    }

    /**
     * @param path depot first, then the stops, as [latitude, longitude]
     */
    public record RouteView(String routeId, String vehicle, int stops, BigDecimal km, long minutes, int lateStops,
            BigDecimal loadKg, BigDecimal utilisationPercent, BigDecimal reportedKm, BigDecimal cost,
            List<String> stopNames, List<BigDecimal[]> path) {
    }

    /** EBIM against Drivin: positive percentages and counts are savings. */
    public record Savings(BigDecimal kmPercent, BigDecimal km, BigDecimal hoursPercent, BigDecimal hours,
            int vehicles, int lateStops, BigDecimal cost, BigDecimal costPercent, BigDecimal co2Kg) {
    }
}
