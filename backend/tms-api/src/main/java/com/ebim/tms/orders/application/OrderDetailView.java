package com.ebim.tms.orders.application;

import com.ebim.tms.orders.domain.OrderPriority;
import com.ebim.tms.orders.domain.OrderStatus;
import com.ebim.tms.orders.domain.TotalsSource;
import com.ebim.tms.orders.domain.TransportOrder;
import com.ebim.tms.orders.domain.PhysicalSource;
import com.ebim.tms.orders.domain.TransportOrderLine;
import com.ebim.tms.shared.geometry.GeometryStatus;
import com.ebim.tms.shared.geometry.PhysicalBlock;
import com.ebim.tms.shared.geometry.StackMode;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OrderFulfillmentStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The single-order view of a {@link TransportOrder}, including every line. Returned by
 * get/create/update/mark-ready/cancel - never by list, which uses {@link OrderView} instead (see
 * that record's class comment for why).
 */
@DeclaredNullability
public record OrderDetailView(
        UUID id,
        String orderNumber,
        @Nullable String externalSource,
        @Nullable String externalReference,
        UUID originId,
        @Nullable String originCode,
        @Nullable String originName,
        UUID destinationId,
        @Nullable String destinationCode,
        @Nullable String destinationName,
        @Nullable String customerName,
        @Nullable String customerReference,
        LocalDate serviceDate,
        OrderPriority priority,
        @Nullable LocalTime requestedWindowStart,
        @Nullable LocalTime requestedWindowEnd,
        OrderStatus status,
        /**
         * What happened to the goods - see {@link OrderFulfillmentStatus}, and note that it is
         * beside {@code status} rather than inside it. Derived from the delivery rows on read,
         * so there is no second copy of the fact to drift.
         */
        OrderFulfillmentStatus fulfillmentStatus,
        @Nullable String cancelReason,
        BigDecimal totalWeightKg,
        BigDecimal totalVolumeM3,
        BigDecimal totalPallets,
        @Nullable BigDecimal declaredWeightKg,
        @Nullable BigDecimal declaredVolumeM3,
        @Nullable BigDecimal declaredPallets,
        TotalsSource totalsSource,
        List<OrderLineView> lines,
        long version,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        // Additive (docs/domain/SPLIT_ORDER_EXECUTION.md, L2): how much of the order is committed to
        // trips and how much is still to place. A READY_FOR_PLANNING order with allocated pallets is
        // partly planned - possibly partly on the road already.
        BigDecimal allocatedWeightKg,
        BigDecimal allocatedVolumeM3,
        BigDecimal allocatedPallets,
        BigDecimal pendingWeightKg,
        BigDecimal pendingVolumeM3,
        BigDecimal pendingPallets,
        /**
         * Load geometry (V62, ADR-022 section 4): what capacity counts as the order's volume, the
         * floor its stacks cover, the tallest stack, the lines that could not be measured (counted,
         * never estimated) and the height {@code H} the lines were stacked against.
         */
        OrderGeometryView geometry,
        // V94 (ADR-042): the order document type, null when the order named none.
        @Nullable UUID orderTypeId,
        // V95 (ADR-043): rescheduled how often, and the redelivery chain - never null.
        OrderAttempts attempts) {

    /** The order's geometry as the order form shows it ("Ocupa: N pilas · m3 efectivos · m2 · alto"). */
    @DeclaredNullability
    public record OrderGeometryView(
            BigDecimal planningVolumeM3,
            BigDecimal floorAreaM2,
            @Nullable BigDecimal maxStackHeightM,
            @Nullable BigDecimal maxUnitHeightM,
            int stacks,
            int unmeasuredLines,
            @Nullable BigDecimal referenceHeightM,
            BigDecimal allocatedFloorAreaM2,
            BigDecimal pendingFloorAreaM2) {

        static OrderGeometryView from(TransportOrder order) {
            int stacks = order.lines().stream()
                    .map(TransportOrderLine::stacks)
                    .filter(java.util.Objects::nonNull)
                    .mapToInt(Integer::intValue)
                    .sum();
            return new OrderGeometryView(order.planningVolumeM3(), order.floorAreaM2(), order.maxStackHeightM(),
                    order.maxUnitHeightM(), stacks, order.geometryUnmeasuredLines(), order.geometryReferenceHeightM(),
                    order.allocated().floorAreaM2(), order.allocation().pending().floorAreaM2());
        }
    }

    /**
     * There is deliberately no overload that defaults {@code fulfillmentStatus}. Every caller has
     * to say what happened to the goods, because the one caller that could honestly assume
     * "nothing yet" is order creation, and a default would let the others assume it by accident -
     * which is how a cancelled-after-delivery order would come back reporting {@code PENDING}.
     */
    public static OrderDetailView from(TransportOrder order, MasterReference origin, MasterReference destination,
            OrderFulfillmentStatus fulfillmentStatus) {
        return from(order, origin, destination, fulfillmentStatus, OrderAttempts.NONE);
    }

    /** {@link #from(TransportOrder, MasterReference, MasterReference, OrderFulfillmentStatus)} with its attempts (V95). */
    public static OrderDetailView from(TransportOrder order, MasterReference origin, MasterReference destination,
            OrderFulfillmentStatus fulfillmentStatus, OrderAttempts attempts) {
        List<OrderLineView> lines = order.lines().stream().map(OrderLineView::from).toList();
        return new OrderDetailView(order.id(), order.orderNumber(), order.externalSource(), order.externalReference(),
                order.originId(), origin == null ? null : origin.code(), origin == null ? null : origin.name(),
                order.destinationId(), destination == null ? null : destination.code(),
                destination == null ? null : destination.name(), order.customerName(), order.customerReference(),
                order.serviceDate(), order.priority(), order.requestedWindowStart(), order.requestedWindowEnd(),
                order.status(), fulfillmentStatus, order.cancelReason(), order.totalWeightKg(), order.totalVolumeM3(),
                order.totalPallets(), order.declaredWeightKg(), order.declaredVolumeM3(), order.declaredPallets(),
                order.totalsSource(),
                lines, order.version(), order.createdAt(), order.updatedAt(),
                order.allocated().weightKg(), order.allocated().volumeM3(), order.allocated().pallets(),
                order.allocation().pending().weightKg(), order.allocation().pending().volumeM3(),
                order.allocation().pending().pallets(), OrderGeometryView.from(order), order.orderTypeId(),
                attempts == null ? OrderAttempts.NONE : attempts);
    }

    @DeclaredNullability
    public record OrderLineView(
            UUID id,
            int lineNumber,
            String materialCode,
            String materialDescription,
            BigDecimal quantity,
            String uom,
            @Nullable BigDecimal unitWeightKg,
            @Nullable BigDecimal unitVolumeM3,
            @Nullable BigDecimal lineWeightKg,
            @Nullable BigDecimal lineVolumeM3,
            @Nullable BigDecimal palletQuantity,
            @Nullable BigDecimal lengthM,
            @Nullable BigDecimal widthM,
            @Nullable BigDecimal heightM,
            @Nullable StackMode stackMode,
            @Nullable Integer stackMaxQuantity,
            @Nullable BigDecimal nestIncrementM,
            @Nullable BigDecimal maxTopLoadKg,
            @Nullable Boolean orientationLocked,
            @Nullable PhysicalSource physicalSource,
            @Nullable Long materialProfileVersion,
            @Nullable GeometryStatus geometryStatus,
            @Nullable String geometryReason,
            @Nullable Integer stacks,
            @Nullable BigDecimal stackHeightM,
            @Nullable BigDecimal effectiveVolumeM3,
            @Nullable BigDecimal floorAreaM2) {

        /**
         * The physical snapshot (V59) travels with the line, so an editor that sends the line back
         * can keep it, and a reader can tell an ERP block from a profile copy.
         */
        static OrderLineView from(TransportOrderLine line) {
            PhysicalBlock block = line.physicalBlock();
            return new OrderLineView(line.id(), line.lineNumber(), line.materialCode(), line.materialDescription(),
                    line.quantity(), line.uom(), line.unitWeightKg(), line.unitVolumeM3(), line.lineWeightKg(),
                    line.lineVolumeM3(), line.palletQuantity(),
                    block == null ? null : block.lengthM(), block == null ? null : block.widthM(),
                    block == null ? null : block.heightM(), block == null ? null : block.stackMode(),
                    block == null ? null : block.stackMaxQuantity(), block == null ? null : block.nestIncrementM(),
                    block == null ? null : block.maxTopLoadKg(), block == null ? null : block.orientationLocked(),
                    line.physicalSource(), line.materialProfileVersion(), line.geometryStatus(), line.geometryReason(),
                    line.stacks(), line.stackHeightM(), line.effectiveVolumeM3(), line.floorAreaM2());
        }
    }
}
