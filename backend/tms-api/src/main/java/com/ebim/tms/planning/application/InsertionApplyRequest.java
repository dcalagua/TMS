package com.ebim.tms.planning.application;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * Inserts an urgent order into the chosen trip (ADR-037).
 *
 * @param tripId       the trip from the options
 * @param version      the trip version the option was computed on
 * @param position     1-based place in the trip's sequence; omitted, the cheapest place is recomputed
 *                     on the trip as it is now
 * @param goodsOnBoard required true for a trip on the road: the office states the order's goods are
 *                     already on that vehicle
 */
public record InsertionApplyRequest(
        @NotNull(message = "is required") UUID tripId,
        @NotNull(message = "is required") Long version,
        @Min(value = 1, message = "must be 1 or more") Integer position,
        Boolean goodsOnBoard) {

    public boolean goodsOnBoardDeclared() {
        return Boolean.TRUE.equals(goodsOnBoard);
    }
}
