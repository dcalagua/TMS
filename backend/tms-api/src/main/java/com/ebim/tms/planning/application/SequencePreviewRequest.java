package com.ebim.tms.planning.application;

import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import java.util.UUID;

/**
 * A stop order the route editor wants measured, without saving it (ADR-031): exactly the
 * destinations the trip stops at, in the order being considered.
 */
public record SequencePreviewRequest(
        @NotEmpty(message = "must contain at least one destination") List<UUID> destinationIds) {
}
