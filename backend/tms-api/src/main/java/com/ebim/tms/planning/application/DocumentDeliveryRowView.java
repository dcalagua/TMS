package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.DocumentDeliveryReason;
import com.ebim.tms.planning.domain.DocumentDeliveryStatus;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.LogisticsDocumentType;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One tracked document in the office monitor (ADR-018).
 *
 * @param inconsistency how the document's state disagrees with the goods' delivery result on this trip
 *     (ADR-009); null when it does not. Shown, never resolved
 */
@DeclaredNullability
public record DocumentDeliveryRowView(
        UUID id,
        UUID tripId,
        String shipmentNumber,
        TripStatus tripStatus,
        @Nullable OffsetDateTime dispatchedAt,
        @Nullable UUID carrierId,
        @Nullable String carrierName,
        @Nullable String vehicleLicensePlate,
        @Nullable String driverName,
        UUID documentId,
        LogisticsDocumentType documentType,
        String documentNumber,
        List<String> orderNumbers,
        @Nullable String customerName,
        DocumentDeliveryStatus status,
        @Nullable DocumentDeliveryReason reasonCode,
        @Nullable String remark,
        @Nullable OffsetDateTime reportedAt,
        @Nullable OffsetDateTime recordedAt,
        @Nullable String recordedByName,
        @Nullable OffsetDateTime returnedAt,
        @Nullable String returnedByName,
        int evidenceCount,
        @Nullable Inconsistency inconsistency) {

    /** Paper and goods told two different stories. */
    public enum Inconsistency {
        DOCUMENT_DELIVERED_GOODS_FAILED,
        GOODS_DELIVERED_DOCUMENT_NOT
    }
}
