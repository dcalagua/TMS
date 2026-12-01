package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.TripStatus;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * A trip as the carrier portal lists it (ADR-018). Plate and driver are the warehouse dispatch's -
 * what physically left - and fall back to the plan's when the dispatch did not say.
 */
public record PortalTripSummaryView(
        UUID tripId,
        String shipmentNumber,
        TripStatus status,
        LocalDate planningDate,
        OffsetDateTime dispatchedAt,
        String originName,
        String vehicleLicensePlate,
        String driverName,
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
        LocationFeed locationFeed) {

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
     * @param lastPositionSource {@code DEVICE} (this portal or the driver app) or {@code GPS}; null when none
     */
    public record LocationFeed(boolean gpsReporting, OffsetDateTime lastPositionAt, String lastPositionSource) {
    }
}
