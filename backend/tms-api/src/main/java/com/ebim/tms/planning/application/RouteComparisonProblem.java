package com.ebim.tms.planning.application;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

/**
 * Somebody else's routes, as data: the stops a competitor's planner (Drivin, ADR-040 pattern) put on
 * each vehicle and in which order, ready to be measured and re-planned in memory by
 * {@link RouteComparisonSimulator}. Nothing here is an order, a location or a vehicle of TMS - the
 * whole problem lives for one request and is never stored.
 *
 * @param depotLatitude  where every route starts (open routes, no return leg - the ProposalMeter rule)
 * @param depotLongitude see {@code depotLatitude}
 * @param stops          every stop with coordinates, in file order
 * @param routes         the competitor's routes, each naming its stops by {@link Stop#key()} in sequence
 */
public record RouteComparisonProblem(BigDecimal depotLatitude, BigDecimal depotLongitude, List<Stop> stops,
        List<BaselineRoute> routes) {

    public RouteComparisonProblem {
        stops = List.copyOf(stops);
        routes = List.copyOf(routes);
    }

    /**
     * One stop of the file.
     *
     * @param key            unique within the problem (the file row, usually)
     * @param serviceMinutes minutes spent at the stop; 0 when the file does not say
     * @param weightKg       null when the file does not say
     * @param volumeM3       null when the file does not say
     */
    public record Stop(String key, String customerCode, String customerName, String address, BigDecimal latitude,
            BigDecimal longitude, LocalTime windowStart, LocalTime windowEnd, int serviceMinutes, BigDecimal weightKg,
            BigDecimal volumeM3) {
    }

    /**
     * One competitor route.
     *
     * @param stopKeys    the stops in the competitor's sequence
     * @param reportedKm  the competitor's own figure for the route, shown beside ours, never compared on
     * @param capacityKg  the vehicle's weight capacity when the file has it, else null
     * @param capacityM3  the vehicle's volume capacity when the file has it, else null
     */
    public record BaselineRoute(String routeId, String vehicleLabel, List<String> stopKeys, BigDecimal reportedKm,
            BigDecimal capacityKg, BigDecimal capacityM3) {

        public BaselineRoute {
            stopKeys = List.copyOf(stopKeys);
        }
    }
}
