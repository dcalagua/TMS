package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.DocumentDeliveryReason;
import com.ebim.tms.planning.domain.DocumentDeliveryStatus;
import com.ebim.tms.planning.domain.TripStatus;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The document-delivery reads behind the carrier portal and the monitor (ADR-018). Implemented in
 * {@code infrastructure} over JDBC.
 */
public interface DocumentDeliveryQueriesPort {

    /** A trip the carrier may see that carries one of the given orders, with that order. */
    record TripOrder(UUID tripId, UUID orderId) {
    }

    /**
     * A trip as the carrier's list shows it, with its document counts and its order counts: the
     * orders on it ({@code ACTIVE} assignments) and how many of them already have a delivery recorded
     * on this trip - the same rule «Pendientes» reads.
     */
    record PortalTripRow(UUID tripId, String shipmentNumber, TripStatus status, LocalDate planningDate,
            UUID planningRunId, UUID vehicleId, UUID driverId, OffsetDateTime dispatchedAt, String dispatchPlate,
            String dispatchDriverName, int stopCount, int documentCount, int pendingCount, int deliveredCount,
            int rejectedCount, int notDeliveredCount, int returnedCount, int orderCount, int recordedOrderCount,
            OffsetDateTime plannedDepartureAt) {

        /** The shape before ADR-044, with no planned departure. */
        @SuppressWarnings("java:S107")
        public PortalTripRow(UUID tripId, String shipmentNumber, TripStatus status, LocalDate planningDate,
                UUID planningRunId, UUID vehicleId, UUID driverId, OffsetDateTime dispatchedAt, String dispatchPlate,
                String dispatchDriverName, int stopCount, int documentCount, int pendingCount, int deliveredCount,
                int rejectedCount, int notDeliveredCount, int returnedCount, int orderCount, int recordedOrderCount) {
            this(tripId, shipmentNumber, status, planningDate, planningRunId, vehicleId, driverId, dispatchedAt,
                    dispatchPlate, dispatchDriverName, stopCount, documentCount, pendingCount, deliveredCount,
                    rejectedCount, notDeliveredCount, returnedCount, orderCount, recordedOrderCount, null);
        }
    }

    /**
     * The monitor's filter, already resolved: instants in the company's zone, a search pattern
     * already escaped. Null fields do not filter.
     */
    record MonitorFilter(UUID companyId, OffsetDateTime dispatchedFrom, OffsetDateTime dispatchedBefore,
            UUID carrierId, DocumentDeliveryStatus status, Boolean returned, String searchPattern, UUID id) {

        public MonitorFilter withoutStatus() {
            return new MonitorFilter(companyId, dispatchedFrom, dispatchedBefore, carrierId, null, null,
                    searchPattern, id);
        }
    }

    record MonitorRow(UUID id, UUID tripId, String shipmentNumber, TripStatus tripStatus,
            OffsetDateTime dispatchedAt, UUID carrierId, UUID vehicleId, UUID driverId, String dispatchPlate,
            String dispatchDriverName, UUID documentId, String documentType, String documentNumber,
            DocumentDeliveryStatus status, DocumentDeliveryReason reasonCode, String remark,
            OffsetDateTime reportedAt, OffsetDateTime recordedAt, String recordedByLabel, OffsetDateTime returnedAt,
            String returnedByLabel, String returnRemark, int evidenceCount, String inconsistency) {
    }

    record StatusTotals(UUID carrierId, long total, long pending, long delivered, long rejected,
            long notDelivered, long returned, long awaitingReturn, long inconsistent) {
    }

    /**
     * One trip, only if this carrier - and, for a driver, this driver (ADR-044) - may see it.
     *
     * @param driverId the driver this caller is, or null for a carrier operator
     */
    Optional<PortalTripRow> carrierTrip(UUID companyId, UUID carrierId, UUID driverId, UUID tripId);

    /** {@link #carrierTrip(UUID, UUID, UUID, UUID)} for the carrier as a whole (every user of the carrier). */
    Optional<PortalTripRow> carrierTrip(UUID companyId, UUID carrierId, UUID tripId);

    /**
     * The carrier's visible trips (ADR-044): the ones not yet dispatched («Próximos») planned for
     * {@code sinceDay} or later, and the ones dispatched since {@code since}. Upcoming trips first, then
     * the newest departures. {@code pendingOnly} filters in the query, before the limit, so a pending
     * trip is never cut by a busy carrier's newer finished ones.
     *
     * @param driverId the driver this caller is, or null for a carrier operator (all the carrier's trips)
     */
    List<PortalTripRow> carrierTrips(UUID companyId, UUID carrierId, UUID driverId, OffsetDateTime since,
            LocalDate sinceDay, boolean pendingOnly, int limit);

    /** Whether a trip is visible to a carrier at all (ADR-018 section 3), ignoring which carrier. */
    boolean isVisibleTrip(UUID companyId, UUID tripId);

    /**
     * Inserts the tracking row for a document on a trip if it is not there yet, and links the orders
     * it covers. Idempotent: materialisation runs from two triggers that can overlap.
     */
    void materialize(UUID companyId, UUID tripId, UUID documentId, String documentType, String documentNumber,
            Collection<UUID> orderIds);

    long monitorCount(MonitorFilter filter);

    List<MonitorRow> monitorPage(MonitorFilter filter, int limit, long offset);

    /** The orders each tracked document covers, for a page of them. */
    Map<UUID, List<UUID>> orderIdsOf(UUID companyId, Collection<UUID> documentDeliveryIds);

    /** Totals by carrier for the filter (status and returned ignored: the totals are those). */
    List<StatusTotals> totalsByCarrier(MonitorFilter filter);

    /** The trips a carrier may see that carry the given orders (ADR-018 section 3). */
    List<TripOrder> visibleTripsCarrying(UUID companyId, Collection<UUID> orderIds);
}
