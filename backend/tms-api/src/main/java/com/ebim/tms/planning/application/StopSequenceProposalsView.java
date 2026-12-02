package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.TripStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * The office's view of a trip's stop order and the driver's proposals (ADR-045):
 * {@code GET /planning/trips/{id}/stop-sequence-proposals}.
 *
 * @param sequenceSource who chose the current order (V78): OPTIMIZED, MANUAL, DRIVER or null
 * @param proposals      newest first
 */
public record StopSequenceProposalsView(
        UUID tripId,
        String shipmentNumber,
        TripStatus tripStatus,
        long tripVersion,
        String sequenceSource,
        OffsetDateTime sequenceChangedAt,
        BigDecimal sequenceBaselineKm,
        BigDecimal sequenceResultKm,
        List<ProposalView> proposals) {

    /**
     * One proposal.
     *
     * @param stops      the pending stops in the proposed order
     * @param applicable whether approving it now would apply: pending, the trip on the road and its pending
     *                   stops still exactly these
     */
    public record ProposalView(UUID id, String status, String proposedByName, OffsetDateTime createdAt,
            long tripVersion, List<ProposedStop> stops, BigDecimal distanceKmBefore, BigDecimal distanceKmAfter,
            Integer windowViolationsBefore, Integer windowViolationsAfter, String decidedByName,
            OffsetDateTime decidedAt, String decisionReason, boolean applicable) {
    }

    /** One stop of a proposal, with the place's name for display. */
    public record ProposedStop(UUID stopId, int sequence, String locationName) {
    }
}
