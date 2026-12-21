package com.ebim.tms.intelligence.application.drivin;

import com.ebim.tms.intelligence.application.smartimport.DrivinRoutesPreset.Field;
import com.ebim.tms.planning.application.RouteComparisonResult.CapacitySource;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * «Comparador Drivin vs EBIM»: the competitor's routes and EBIM's plan for the same stops, side by
 * side, on one ruler. Nothing of it is stored.
 */
@DeclaredNullability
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
        DepotSource depotSource,
        DistanceMode distanceMode,
        CapacitySource capacitySource,
        String engine,
        long optimisationMillis,
        @Nullable BigDecimal costPerKm,
        BigDecimal co2KgPerKm,
        SideView drivin,
        SideView ebim,
        Savings savings) {

    /** Where the depot both plans start from came from. */
    public enum DepotSource {
        REQUEST,
        FILE,
        /** Neither gave one: the centre of the stops. */
        CENTROID
    }

    public enum DistanceMode {
        /** Every leg was measured by the routing provider or its cache. */
        ROAD,
        /** Some leg is the local straight-line estimate. */
        ESTIMATED
    }

    @DeclaredNullability
    public record MappingLine(Field field, String column) {
    }

    @DeclaredNullability
    public record ExcludedStop(int rowNumber, String routeId, String customer, @Nullable String address) {
    }

    @DeclaredNullability
    public record SideView(int vehiclesUsed, int stops, int unplannedStops, BigDecimal km, BigDecimal hours,
            long minutes, int lateStops, @Nullable BigDecimal utilisationPercent, @Nullable BigDecimal cost,
            BigDecimal co2Kg, @Nullable BigDecimal reportedKm, List<RouteView> routes) {
    }

    /**
     * @param path depot first, then the stops, as [latitude, longitude]
     */
    @DeclaredNullability
    public record RouteView(String routeId, @Nullable String vehicle, int stops, BigDecimal km, long minutes,
            int lateStops, @Nullable BigDecimal loadKg, @Nullable BigDecimal utilisationPercent,
            @Nullable BigDecimal reportedKm, @Nullable BigDecimal cost, List<String> stopNames,
            List<BigDecimal[]> path) {
    }

    /** EBIM against Drivin: positive percentages and counts are savings. */
    @DeclaredNullability
    public record Savings(BigDecimal kmPercent, BigDecimal km, BigDecimal hoursPercent, BigDecimal hours,
            int vehicles, int lateStops, @Nullable BigDecimal cost, @Nullable BigDecimal costPercent,
            BigDecimal co2Kg) {
    }
}
