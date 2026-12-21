package com.ebim.tms.planning.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The answer to {@code PUT /portal/trips/{id}/stop-sequence} (ADR-045).
 *
 * @param outcome    what saving did
 * @param proposalId the proposal, when {@code PROPOSED}
 * @param route      the route as it is now
 */
@DeclaredNullability
public record StopReorderResultView(Outcome outcome, @Nullable UUID proposalId, PortalRouteView route) {

    /** What saving a new order did. */
    public enum Outcome {
        /** FREE: the order is the trip's now. */
        APPLIED,
        /** APPROVAL: sent to the office. */
        PROPOSED,
        /** The same {@code Idempotency-Key} again: nothing was done twice. */
        REPLAYED
    }
}
