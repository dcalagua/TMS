package com.ebim.tms.planning.application;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * A driver's order for the pending stops of their trip (ADR-045).
 *
 * @param stopIds     the trip's PENDING stops, each once, in the new order. The resolved stops (and the one
 *                    the vehicle is at) are not sent: they stay in front, as they are
 * @param tripVersion the {@code tripVersion} of the route the order was computed on; required to save, ignored
 *                    by the preview
 */
public record StopSequenceRequest(
        @NotEmpty(message = "must contain at least one stop") @Size(max = 500, message = "at most 500 stops")
        List<UUID> stopIds,
        Long tripVersion) {
}
