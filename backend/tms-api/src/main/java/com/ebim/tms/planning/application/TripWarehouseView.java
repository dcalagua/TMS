package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.DispatchSource;
import com.ebim.tms.planning.domain.DispatchVerificationStatus;
import com.ebim.tms.planning.domain.ExternalDispatchOrderMatch;
import com.ebim.tms.planning.domain.ExternalDispatchOutcome;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.DispatchConfirmationResult;
import com.ebim.tms.shared.settings.DispatchConfirmationMode;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The trip workspace's "Warehouse dispatch" card (ADR-013): how the trip departed, what the
 * warehouse said, and how the two compare. Plan and reality side by side, never merged.
 *
 * @param verificationStatus derived: UNVERIFIED with no current document, MISMATCH when any current
 *     document is, MATCHED (or OVERRIDDEN) otherwise
 */
@DeclaredNullability
public record TripWarehouseView(
        UUID tripId,
        String shipmentNumber,
        DispatchConfirmationMode dispatchConfirmationMode,
        @Nullable DispatchSource dispatchSource,
        @Nullable OffsetDateTime actualDepartureAt,
        DispatchVerificationStatus verificationStatus,
        List<Document> documents,
        List<Milestone> milestones) {

    /** What the warehouse tells about a load before it leaves ({@code ck_warehouse_milestone_type}, V53). */
    public enum MilestoneType {
        LOADING_STARTED,
        LOAD_READY,
        LOAD_CANCELLED
    }

    @DeclaredNullability
    public record Document(
            UUID id,
            String sourceSystem,
            String dispatchReference,
            int revision,
            boolean current,
            ExternalDispatchOutcome outcome,
            DispatchVerificationStatus verificationStatus,
            @Nullable String loadReference,
            @Nullable String warehouseCode,
            OffsetDateTime actualDispatchAt,
            @Nullable String carrierCode,
            @Nullable String carrierName,
            @Nullable String vehicleLicensePlate,
            // Contract v1.1 (V60): stored and shown, never compared.
            @Nullable String vehicleTrailerPlate,
            @Nullable String driverName,
            @Nullable String driverDocumentNumber,
            @Nullable String sealNumber,
            @Nullable String transportDocumentNumber,
            @Nullable Integer totalHandlingUnits,
            @Nullable BigDecimal totalWeightKg,
            @Nullable BigDecimal totalVolumeM3,
            OffsetDateTime receivedAt,
            List<DispatchConfirmationResult.Discrepancy> discrepancies,
            List<Order> orders) {
    }

    /** The geometry fields are contract v1.1 (V60): what the warehouse computed, null when not said. */
    @DeclaredNullability
    public record Order(@Nullable UUID orderId, String externalSource, String externalReference,
            @Nullable String warehouseOrderNumber, @Nullable String status, @Nullable Integer handlingUnits,
            @Nullable BigDecimal weightKg, @Nullable BigDecimal volumeM3, ExternalDispatchOrderMatch matchResult,
            @Nullable Integer stacks, @Nullable BigDecimal effectiveVolumeM3, @Nullable BigDecimal loadingMeters,
            @Nullable String geometryReason) {
    }

    @DeclaredNullability
    public record Milestone(MilestoneType type, String eventId, @Nullable String loadReference,
            @Nullable String warehouseCode, OffsetDateTime occurredAt, OffsetDateTime receivedAt) {
    }
}
