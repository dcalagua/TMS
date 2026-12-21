package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.EtaSource;
import com.ebim.tms.planning.domain.LiveFleetAssessment.MarkerState;
import com.ebim.tms.planning.domain.LiveFleetAssessment.ScheduleState;
import com.ebim.tms.planning.domain.LiveFleetAssessment.Signal;
import com.ebim.tms.planning.domain.StopExecutionStatus;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * {@code GET /monitoring/live-fleet} (ADR-033): every trip on the road with its last position and
 * how it stands. Compact by design - the screen polls it every {@code refreshSeconds} - so the
 * stops, the trail and the orders are in {@link TripDetail}, asked when a vehicle is opened.
 */
@DeclaredNullability
public record LiveFleetView(
        OffsetDateTime generatedAt,
        long staleAfterSeconds,
        long refreshSeconds,
        Totals totals,
        List<Vehicle> vehicles) {

    @DeclaredNullability
    public record Totals(int total, int onTime, int atRisk, int late, int noSignal, int unknown) {
    }

    /**
     * One trip on the road.
     *
     * @param state the marker colour: {@code LATE} before {@code NO_SIGNAL} before the schedule
     */
    @DeclaredNullability
    public record Vehicle(
            UUID tripId,
            String shipmentNumber,
            TripStatus tripStatus,
            @Nullable UUID carrierId,
            @Nullable String carrierName,
            @Nullable String vehiclePlate,
            @Nullable String driverName,
            @Nullable OffsetDateTime departedAt,
            MarkerState state,
            Signal signal,
            ScheduleState scheduleState,
            @Nullable Position position,
            @Nullable NextStop nextStop,
            int stopsDone,
            int stopsTotal,
            int openIncidents,
            boolean vehicleHasGps,
            /**
             * ADR-047: since when the vehicle has not moved (within the stationary radius), when that is at
             * least the configured minutes and it is not at a stop being served; null otherwise. Informative.
             */
            @Nullable OffsetDateTime stoppedSince,
            @Nullable Integer stoppedMinutes) {

        @SuppressWarnings("java:S107")
        public Vehicle(UUID tripId, String shipmentNumber, TripStatus tripStatus, UUID carrierId, String carrierName,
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
    @DeclaredNullability
    public record Position(BigDecimal latitude, BigDecimal longitude, OffsetDateTime recordedAt, String source,
            @Nullable BigDecimal speedKph, @Nullable BigDecimal headingDegrees, long ageSeconds) {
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
    @DeclaredNullability
    public record NextStop(UUID stopId, int sequence, @Nullable String name, @Nullable BigDecimal latitude,
            @Nullable BigDecimal longitude, StopExecutionStatus executionStatus, @Nullable LocalTime windowStart,
            @Nullable LocalTime windowEnd, @Nullable OffsetDateTime etaAt, @Nullable EtaBasis etaBasis,
            @Nullable EtaSource etaSource, long minutesLate) {
    }

    /** Where the hour shown for the next stop comes from. */
    public enum EtaBasis {
        /** The last position, by the local estimate. */
        LIVE_POSITION,
        /** The schedule stamped on the plan (ADR-011). */
        PLAN,
        /** The vehicle is there: the hour is its arrival. */
        AT_STOP
    }

    /** {@code GET /monitoring/live-fleet/{tripId}}: the vehicle plus what the drawer draws. */
    @DeclaredNullability
    public record TripDetail(Vehicle vehicle, @Nullable Place origin, List<Stop> stops, List<TrackPoint> track,
            List<OrderRef> nextStopOrders) {
    }

    @DeclaredNullability
    public record Place(String name, @Nullable BigDecimal latitude, @Nullable BigDecimal longitude) {
    }

    @DeclaredNullability
    public record Stop(UUID stopId, int sequence, @Nullable String name, @Nullable String address,
            @Nullable BigDecimal latitude, @Nullable BigDecimal longitude, StopExecutionStatus executionStatus,
            @Nullable LocalTime windowStart, @Nullable LocalTime windowEnd, @Nullable OffsetDateTime plannedEtaAt,
            @Nullable OffsetDateTime actualArrivalAt, @Nullable OffsetDateTime actualDepartureAt) {
    }

    @DeclaredNullability
    public record TrackPoint(BigDecimal latitude, BigDecimal longitude, OffsetDateTime recordedAt, String source) {
    }

    /** An order delivered at the next stop - what "Compartir seguimiento" (ADR-029) links to. */
    @DeclaredNullability
    public record OrderRef(UUID orderId, String orderNumber, @Nullable String customerName) {
    }
}
