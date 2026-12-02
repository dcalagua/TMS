package com.ebim.tms.planning.application;

import java.util.UUID;

/**
 * The answer to {@code PUT /portal/trips/{id}/stop-sequence} (ADR-045).
 *
 * @param outcome    {@code APPLIED} (FREE: the order is the trip's now), {@code PROPOSED} (APPROVAL: sent to the
 *                   office) or {@code REPLAYED} (the same {@code Idempotency-Key} again: nothing was done twice)
 * @param proposalId the proposal, when {@code PROPOSED}
 * @param route      the route as it is now
 */
public record StopReorderResultView(String outcome, UUID proposalId, PortalRouteView route) {
}
