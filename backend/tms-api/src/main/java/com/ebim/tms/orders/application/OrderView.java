package com.ebim.tms.orders.application;

import com.ebim.tms.orders.domain.OrderPriority;
import com.ebim.tms.orders.domain.OrderStatus;
import com.ebim.tms.orders.domain.TotalsSource;
import com.ebim.tms.orders.domain.TransportOrder;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OrderFulfillmentStatus;
import com.ebim.tms.shared.reference.RouteReference;
import com.ebim.tms.shared.reference.RouteResolution;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The list-row view of a {@link TransportOrder}: origin/destination names and a line
 * <em>count</em>, never the lines themselves - the same N+1-avoiding split
 * {@link com.ebim.tms.masterdata.application.RouteView} uses against
 * {@link com.ebim.tms.masterdata.application.RouteDetailView}. See {@link OrderDetailView} for
 * the shape every other endpoint returns.
 */
@DeclaredNullability
public record OrderView(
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
         * What happened to the goods, which {@code status} deliberately does not say. An order is
         * {@code PLANNED} while it is delivered, refused or brought back; see
         * {@link OrderFulfillmentStatus} for why the two are separate columns rather than one
         * enum with more values.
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
        int lineCount,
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
         * Load geometry (V62, ADR-022 section 4) for the list's "Ocupa" column - the same figures
         * {@link OrderDetailView.OrderGeometryView} carries, read from the order header, plus the
         * stack count summed by the same grouped query that counts the lines (never the lines).
         */
        OrderGeometrySummary geometry,
        /**
         * The list's "Ruta" and "Zona" columns: the master route resolved from the order's origin
         * and destination (ADR-014 section 6), as Programación y Liberación shows it - RESOLVED,
         * AMBIGUOUS, NOT_FOUND or NOT_CONFIGURED. Never the trip the order was planned on, and never
         * persisted: a route edited in the master shows at the next read.
         */
        RouteResolution.Status routeResolution,
        /** The resolved route; all three null unless {@code routeResolution} is RESOLVED. */
        @Nullable UUID routeId,
        @Nullable String routeCode,
        @Nullable String routeName,
        /** The resolved route's zone; null when the route did not resolve or has no zone. */
        @Nullable String zoneCode,
        @Nullable String zoneName,
        // V94 (ADR-042): the order document type, null when the order named none.
        @Nullable UUID orderTypeId,
        // V95 (ADR-043): rescheduled how often, and the redelivery chain - never null.
        OrderAttempts attempts) {

    /** What the list shows of an order's geometry. {@code stacks} is null when no line was measured. */
    @DeclaredNullability
    public record OrderGeometrySummary(
            BigDecimal planningVolumeM3,
            BigDecimal floorAreaM2,
            @Nullable BigDecimal maxStackHeightM,
            @Nullable BigDecimal maxUnitHeightM,
            @Nullable Integer stacks,
            int unmeasuredLines,
            @Nullable BigDecimal referenceHeightM) {
    }

    /** The pre-V62 shape: a line count and no geometry figures beyond the order header. */
    public static OrderView from(TransportOrder order, MasterReference origin, MasterReference destination,
            long lineCount, OrderFulfillmentStatus fulfillmentStatus) {
        return from(order, origin, destination, lineCount, null, fulfillmentStatus, null, null);
    }

    /**
     * {@code stacks} is the sum of the measured lines' stacks, or null when none was measured;
     * {@code resolution} is the order's route resolution, or null when it was not computed;
     * {@code zone} is the resolved route as masterdata names it with its zone, or null.
     */
    public static OrderView from(TransportOrder order, MasterReference origin, MasterReference destination,
            long lineCount, Integer stacks, OrderFulfillmentStatus fulfillmentStatus, RouteResolution resolution,
            RouteReference zone) {
        return from(order, origin, destination, lineCount, stacks, fulfillmentStatus, resolution, zone,
                OrderAttempts.NONE);
    }

    public static OrderView from(TransportOrder order, MasterReference origin, MasterReference destination,
            long lineCount, Integer stacks, OrderFulfillmentStatus fulfillmentStatus, RouteResolution resolution,
            RouteReference zone, OrderAttempts attempts) {
        RouteResolution.ResolvedRoute route = resolution == null ? null : resolution.route().orElse(null);
        return new OrderView(order.id(), order.orderNumber(), order.externalSource(), order.externalReference(),
                order.originId(), origin == null ? null : origin.code(), origin == null ? null : origin.name(),
                order.destinationId(), destination == null ? null : destination.code(),
                destination == null ? null : destination.name(), order.customerName(), order.customerReference(),
                order.serviceDate(), order.priority(), order.requestedWindowStart(), order.requestedWindowEnd(),
                order.status(), fulfillmentStatus, order.cancelReason(), order.totalWeightKg(), order.totalVolumeM3(),
                order.totalPallets(), order.declaredWeightKg(), order.declaredVolumeM3(), order.declaredPallets(),
                order.totalsSource(),
                (int) lineCount, order.version(), order.createdAt(), order.updatedAt(),
                order.allocated().weightKg(), order.allocated().volumeM3(), order.allocated().pallets(),
                order.allocation().pending().weightKg(), order.allocation().pending().volumeM3(),
                order.allocation().pending().pallets(),
                new OrderGeometrySummary(order.planningVolumeM3(), order.floorAreaM2(), order.maxStackHeightM(),
                        order.maxUnitHeightM(), stacks, order.geometryUnmeasuredLines(),
                        order.geometryReferenceHeightM()),
                resolution == null ? null : resolution.status(),
                route == null ? null : route.routeId(), route == null ? null : route.code(),
                route == null ? null : route.name(),
                route == null || zone == null ? null : zone.zoneCode(),
                route == null || zone == null ? null : zone.zoneName(),
                order.orderTypeId(), attempts == null ? OrderAttempts.NONE : attempts);
    }
}
