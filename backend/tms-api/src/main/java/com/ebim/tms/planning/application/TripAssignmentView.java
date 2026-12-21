package com.ebim.tms.planning.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One active order-to-trip assignment as the API reports it.
 *
 * <p>{@code assignedWeightKg}/{@code assignedVolumeM3}/{@code assignedPallets} are the amounts
 * from the assignment row, not from the order header: today they are identical (V1 assigns whole
 * orders), and the day a partial assignment exists this view keeps telling the truth about what
 * is actually on the truck.
 */
@DeclaredNullability
public record TripAssignmentView(
        UUID assignmentId,
        UUID orderId,
        String orderNumber,
        UUID destinationId,
        @Nullable String destinationCode,
        @Nullable String destinationName,
        @Nullable String customerName,
        LocalDate serviceDate,
        String priority,
        @Nullable LocalTime requestedWindowStart,
        @Nullable LocalTime requestedWindowEnd,
        BigDecimal assignedWeightKg,
        BigDecimal assignedVolumeM3,
        BigDecimal assignedPallets,
        boolean wholeOrder,
        OffsetDateTime assignedAt,
        // Additive (V62, ADR-022 section 6): the floor this assignment takes and the tallest stack it
        // carries, from the assignment row like the three amounts above. Height null = not measured.
        BigDecimal assignedFloorAreaM2,
        @Nullable BigDecimal assignedStackHeightM) {
}
