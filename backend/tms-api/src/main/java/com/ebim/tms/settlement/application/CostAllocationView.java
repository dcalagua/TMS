package com.ebim.tms.settlement.application;

import com.ebim.tms.settlement.domain.AllocationCostSource;
import com.ebim.tms.settlement.domain.AllocationTrigger;
import com.ebim.tms.settlement.domain.CostAllocationLine;
import com.ebim.tms.settlement.domain.CostAllocationRun;
import com.ebim.tms.settlement.domain.UnallocatedReason;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.settings.CostAllocationBasis;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A trip's allocation (V68, ADR-026): the current run with what each order received, and every
 * earlier version - recalculating never overwrites, so they are all still here.
 *
 * @param current  null when the trip was never allocated
 * @param versions every run, newest first, without their rows
 */
@DeclaredNullability
public record CostAllocationView(UUID tripId, @Nullable RunView current, List<RunView> versions) {

    @DeclaredNullability
    public record RunView(
            UUID id,
            int version,
            CostAllocationBasis basis,
            AllocationCostSource costSource,
            String currency,
            BigDecimal costAmount,
            BigDecimal allocatedAmount,
            int orderCount,
            int unallocatedOrderCount,
            @Nullable UnallocatedReason unallocatedReason,
            LocalDate serviceDate,
            @Nullable String shipmentNumber,
            @Nullable String routeLabel,
            AllocationTrigger trigger,
            OffsetDateTime computedAt,
            @Nullable UUID computedBy,
            @Nullable OffsetDateTime supersededAt,
            List<LineView> lines) {

        static RunView of(CostAllocationRun run, List<CostAllocationLine> lines) {
            return new RunView(run.id(), run.version(), run.basis(), run.costSource(), run.currency(),
                    run.costAmount(), run.allocatedAmount(), run.orderCount(), run.unallocatedOrderCount(),
                    run.unallocatedReason(), run.serviceDate(), run.shipmentNumber(), run.routeLabel(), run.trigger(),
                    run.computedAt(), run.computedBy(), run.supersededAt(), lines.stream().map(LineView::of).toList());
        }
    }

    /** One order's part. {@code allocatedAmount} null with a {@code reason}: it could not be measured. */
    @DeclaredNullability
    public record LineView(
            UUID orderId,
            String orderNumber,
            @Nullable String customerLabel,
            @Nullable String destinationLabel,
            BigDecimal weightKg,
            BigDecimal volumeM3,
            BigDecimal pallets,
            BigDecimal floorAreaM2,
            @Nullable BigDecimal basisQuantity,
            @Nullable BigDecimal share,
            @Nullable BigDecimal allocatedAmount,
            @Nullable UnallocatedReason reason) {

        static LineView of(CostAllocationLine line) {
            return new LineView(line.orderId(), line.orderNumber(), line.customerLabel(), line.destinationLabel(),
                    line.weightKg(), line.volumeM3(), line.pallets(), line.floorAreaM2(), line.basisQuantity(),
                    line.share(), line.allocatedAmount(),
                    line.reason() == null ? null : UnallocatedReason.valueOf(line.reason()));
        }
    }
}
