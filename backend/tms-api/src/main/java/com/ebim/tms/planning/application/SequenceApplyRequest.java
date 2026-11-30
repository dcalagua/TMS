package com.ebim.tms.planning.application;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.UUID;

/**
 * Applies a stop order the planner reviewed (ADR-031).
 *
 * @param destinationIds exactly the destinations the trip stops at, in the new order - the
 *                       proposal's {@code proposed.destinationIds} or the route editor's list
 * @param version        the trip version the proposal was computed on; a trip changed since is
 *                       refused with 409 rather than resequenced on a stale picture
 * @param source         {@code OPTIMIZED} (the default) or {@code MANUAL}
 */
public record SequenceApplyRequest(
        @NotEmpty(message = "must contain at least one destination") List<UUID> destinationIds,
        @NotNull(message = "is required") Long version,
        @Pattern(regexp = "OPTIMIZED|MANUAL", message = "must be OPTIMIZED or MANUAL") String source) {

    public String sourceOrDefault() {
        return source == null ? "OPTIMIZED" : source;
    }
}
