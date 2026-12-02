package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.LiveFleetAssessment.MarkerState;
import com.ebim.tms.planning.domain.LiveFleetAssessment.ScheduleState;
import com.ebim.tms.planning.domain.LiveFleetAssessment.Signal;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * {@code GET /monitoring/live-fleet} (ADR-033): every trip on the road with its last position and
 * how it stands. Compact by design - the screen polls it every {@code refreshSeconds} - so the
 * stops, the trail and the orders are in {@link TripDetail}, asked when a vehicle is opened.
 */
public record LiveFleetView(
        OffsetDateTime generatedAt,
        long staleAfterSeconds,
        long refreshSeconds,
        Totals totals,
        List<Vehicle> vehicles) {

    public record Totals(int total, int onTime, int atRisk, int late, int noSignal, int unknown) {
    }

    /**
     * One trip on the road.
     *
     * @param state the marker colour: {@code LATE} before {@code NO_SIGNAL} before the schedule
     */
    public record Vehicle(
            UUID tripId,
            String shipmentNumber,
            String tripStatus,
            UUID carrierId,
            String carrierName,
            String vehiclePlate,
            String driverName,
            OffsetDateTime departedAt,
            MarkerState state,
            Signal signal,
            ScheduleState scheduleState,
            Position position,
            NextStop nextStop,
            int stopsDone,
            int stopsTotal,
            int openIncidents,
            boolean vehicleHasGps,
            /**
             * ADR-047: since when the vehicle has not moved (within the stationary radius), when that is at
             * least the configured minutes and it is not at a stop being served; null otherwise. Informative.
             */
            OffsetDateTime stoppedSince,
            Integer stoppedMinutes) {

        @SuppressWarnings("java:S107")
        public Vehicle(UUID tripId, String shipmentNumber, String tripStatus, UUID carrierId, String carrierName,
                String vehiclePlate, String driverName, OffsetDateTime departedAt, MarkerState state, Signal signal,
                ScheduleState scheduleState, Position position, NextStop nextStop, int stopsDone, int stopsTotal,
                int openIncidents, boolean vehicleHasGps) {
            this(tripId, shipmentNumber, tripStatus, carrierId, carrierName, vehiclePlate, driverName, departedAt,
                    state, signal, scheduleState, position, nextStop, stopsDone, stopsTotal, openIncidents,
                    vehicleHasGps, null, null);
        }
    }

    /**
     * The newest stored position.
     *
     * @param source     the feed's slug: {@code carrier-portal}, {@code demo-simulator} or a provider's
     * @param ageSeconds how old it was when this answer was built
     */
    public record Position(BigDecimal latitude, BigDecimal longitude, OffsetDateTime recordedAt, String source,
            BigDecimal speedKph, BigDecimal headingDegrees, long ageSeconds) {
    }

    /**
     * The first unresolved stop.
     *
     * @param etaBasis   {@code LIVE_POSITION} (from the last position, local estimate),
     *                   {@code PLAN} (the stamped ADR-011 schedule) or {@code AT_STOP} (it is there:
     *                   the "ETA" is the arrival); null with no estimate
     * @param etaSource  ADR-011's provenance of the weakest leg ({@code FALLBACK} for every live
     *                   estimate - it is a straight-line estimate and says so)
     * @param minutesLate how far past the window's end the estimate lands; 0 when not late
     */
    public record NextStop(UUID stopId, int sequence, String name, BigDecimal latitude, BigDecimal longitude,
            String executionStatus, LocalTime windowStart, LocalTime windowEnd, OffsetDateTime etaAt,
            String etaBasis, String etaSource, long minutesLate) {
    }

    /** {@code GET /monitoring/live-fleet/{tripId}}: the vehicle plus what the drawer draws. */
    public record TripDetail(Vehicle vehicle, Place origin, List<Stop> stops, List<TrackPoint> track,
            List<OrderRef> nextStopOrders) {
    }

    public record Place(String name, BigDecimal latitude, BigDecimal longitude) {
    }

    public record Stop(UUID stopId, int sequence, String name, String address, BigDecimal latitude,
            BigDecimal longitude, String executionStatus, LocalTime windowStart, LocalTime windowEnd,
            OffsetDateTime plannedEtaAt, OffsetDateTime actualArrivalAt, OffsetDateTime actualDepartureAt) {
    }

    public record TrackPoint(BigDecimal latitude, BigDecimal longitude, OffsetDateTime recordedAt, String source) {
    }

    /** An order delivered at the next stop - what "Compartir seguimiento" (ADR-029) links to. */
    public record OrderRef(UUID orderId, String orderNumber, String customerName) {
    }
}
