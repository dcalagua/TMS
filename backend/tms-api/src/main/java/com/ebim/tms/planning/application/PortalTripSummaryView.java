package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A trip as the carrier portal lists it (ADR-018). Plate and driver are the warehouse dispatch's -
 * what physically left - and fall back to the plan's when the dispatch did not say.
 *
 * <p>ADR-044: {@code phase} is where the trip stands for the driver - {@code UPCOMING} (confirmed, not
 * dispatched yet: «Próximos»), {@code ON_ROAD} («En ruta») or {@code FINISHED} («Finalizados»).
 * {@code dispatchedAt} is the warehouse dispatch time, else the departure TMS recorded; null while upcoming.
 */
@DeclaredNullability
public record PortalTripSummaryView(
        UUID tripId,
        String shipmentNumber,
        TripStatus status,
        LocalDate planningDate,
        @Nullable OffsetDateTime dispatchedAt,
        @Nullable String originName,
        @Nullable String vehicleLicensePlate,
        @Nullable String driverName,
        int stopCount,
        int documentCount,
        int pendingCount,
        int deliveredCount,
        int rejectedCount,
        int notDeliveredCount,
        int returnedCount,
        /** The orders on the trip (ACTIVE assignments). */
        int orderCount,
        /**
         * How many of them have a delivery recorded on this trip, with any result - the carrier's
         * report is what is counted, not a good outcome. The same rule «Pendientes» reads.
         */
        int recordedOrderCount,
        @Nullable LocationFeed locationFeed,
        Phase phase,
        @Nullable OffsetDateTime plannedDepartureAt) {

    /** Where the trip stands for the driver (ADR-044). */
    public enum Phase {
        UPCOMING, ON_ROAD, FINISHED;

        public static Phase of(TripStatus status) {
            return switch (status) {
                case IN_TRANSIT -> ON_ROAD;
                case COMPLETED, CANCELLED -> FINISHED;
                default -> UPCOMING;
            };
        }
    }

    /** The pre-ADR-044 shape, for callers that build one by hand: the phase follows the status. */
    @SuppressWarnings("java:S107")
    public PortalTripSummaryView(UUID tripId, String shipmentNumber, TripStatus status, LocalDate planningDate,
            OffsetDateTime dispatchedAt, String originName, String vehicleLicensePlate, String driverName,
            int stopCount, int documentCount, int pendingCount, int deliveredCount, int rejectedCount,
            int notDeliveredCount, int returnedCount, int orderCount, int recordedOrderCount,
            LocationFeed locationFeed) {
        this(tripId, shipmentNumber, status, planningDate, dispatchedAt, originName, vehicleLicensePlate, driverName,
                stopCount, documentCount, pendingCount, deliveredCount, rejectedCount, notDeliveredCount,
                returnedCount, orderCount, recordedOrderCount, locationFeed, status == null ? null : Phase.of(status),
                null);
    }

    /** Who sent a trip's latest position. */
    public enum PositionSource {
        /** The driver's phone: this portal or the driver app. */
        DEVICE,
        /** The truck's telematics. */
        GPS
    }

    /**
     * Whether the office already sees this truck without the driver's help, for the portal's «Comparte tu
     * ubicación» banner (ADR-033). Only for a trip on the road; {@code null} otherwise.
     *
     * <p>{@code gpsReporting} is true when the trip's latest position came from a telematics feed (not the
     * driver's phone) within the last {@link PortalTripService#GPS_FEED_FRESH} - a carrier session cannot
     * read the shipper's device mappings (V85 {@code p_carrier_scope}), so what the portal can honestly
     * say is whether a GPS is <em>reporting</em>, not whether one is installed.
     *
     * @param gpsReporting       a vendor feed reported recently
     * @param lastPositionAt     the trip's latest position, whoever sent it; null when there is none
     * @param lastPositionSource who sent it; null when there is none
     */
    @DeclaredNullability
    public record LocationFeed(boolean gpsReporting, @Nullable OffsetDateTime lastPositionAt,
            @Nullable PositionSource lastPositionSource) {
    }
}
