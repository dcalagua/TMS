package com.ebim.tms.planning.application;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.UUID;

/**
 * Applies a new order for the pending stops of a trip on the road (ADR-037).
 *
 * @param pendingDestinationIds the pending stops in the new order - exactly the ones still pending, once
 *                              each; the fixed stops are not sent and do not move
 * @param version               the trip version the proposal was computed on
 * @param source                {@code OPTIMIZED} (default) or {@code MANUAL}, as in ADR-034
 */
public record EnRouteApplyRequest(
        @NotEmpty(message = "must contain at least one destination") List<UUID> pendingDestinationIds,
        @NotNull(message = "is required") Long version,
        @Pattern(regexp = "OPTIMIZED|MANUAL", message = "must be OPTIMIZED or MANUAL") String source) {

    public String sourceOrDefault() {
        return source == null ? "OPTIMIZED" : source;
    }
}
