package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.ShipmentDocumentState;
import com.ebim.tms.planning.domain.TripStatus;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** The shipment-tracking report's reads (ADR-019). Implemented in {@code infrastructure} over JDBC. */
public interface ShipmentTrackingQueriesPort {

    record Filter(UUID companyId, OffsetDateTime dispatchedFrom, OffsetDateTime dispatchedBefore,
            UUID carrierId, TripStatus status, ShipmentDocumentState documents, String searchPattern) {
    }

    record Row(UUID tripId, String shipmentNumber, TripStatus tripStatus, LocalDate planningDate,
            UUID carrierId, UUID planningRunId, UUID vehicleId, UUID driverId, String dispatchReference,
            OffsetDateTime dispatchedAt, String dispatchVerification, String dispatchPlate, String dispatchDriverName,
            int stopsTotal, int stopsResolved, int documentCount, int pendingCount, int deliveredCount,
            int rejectedCount, int notDeliveredCount, int returnedCount, int inconsistentCount,
            OffsetDateTime lastReportAt) {
    }

    record Stop(UUID stopId, UUID tripId, int sequence, UUID destinationId, String executionStatus) {
    }

    record Totals(long shipments, long inTransit, long completed, long withPendingDocuments,
            long documentsTotal, long documentsPending, long documentsDelivered, long documentsRejected,
            long documentsNotDelivered, long awaitingReturn, long dispatchMismatches) {
    }

    /** (document delivery id, trip, status) for the documents of a page of trips. */
    record TrackedDocument(UUID id, UUID tripId, String status) {
    }

    long count(Filter filter);

    List<TrackedDocument> documentsOf(UUID companyId, Collection<UUID> tripIds);

    List<Row> page(Filter filter, int limit, long offset);

    /** The stops of a page of trips, in sequence. */
    List<Stop> stopsOf(UUID companyId, Collection<UUID> tripIds);

    Totals totals(Filter filter);
}
