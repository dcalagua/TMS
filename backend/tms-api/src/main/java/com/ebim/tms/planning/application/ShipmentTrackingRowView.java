package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.DispatchVerificationStatus;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One dispatched shipment in the tracking report (ADR-019 section 2): what the warehouse says left -
 * reference, time, plate and driver, verification against the plan - with its stop progress and its
 * documents (ADR-018). Plate and driver fall back to the plan's when the dispatch did not name them.
 */
@DeclaredNullability
public record ShipmentTrackingRowView(
        UUID tripId,
        String shipmentNumber,
        TripStatus tripStatus,
        LocalDate planningDate,
        @Nullable UUID carrierId,
        @Nullable String carrierName,
        String dispatchReference,
        OffsetDateTime dispatchedAt,
        DispatchVerificationStatus dispatchVerification,
        @Nullable String vehicleLicensePlate,
        @Nullable String driverName,
        @Nullable String originName,
        @Nullable BigDecimal originLatitude,
        @Nullable BigDecimal originLongitude,
        int stopsTotal,
        int stopsResolved,
        int documentCount,
        int pendingCount,
        int deliveredCount,
        int rejectedCount,
        int notDeliveredCount,
        int returnedCount,
        int inconsistentCount,
        @Nullable OffsetDateTime lastReportAt,
        List<ShipmentTrackingStopView> stops) {
}
