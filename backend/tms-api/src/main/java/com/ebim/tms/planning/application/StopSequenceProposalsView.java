package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.port.StopSequenceProposalStorePort;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The office's view of a trip's stop order and the driver's proposals (ADR-045):
 * {@code GET /planning/trips/{id}/stop-sequence-proposals}.
 *
 * @param sequenceSource who chose the current order (V78); null while it is the assignment order
 * @param proposals      newest first
 */
@DeclaredNullability
public record StopSequenceProposalsView(
        UUID tripId,
        String shipmentNumber,
        TripStatus tripStatus,
        long tripVersion,
        SequenceOptimizationView.@Nullable ChangeSource sequenceSource,
        @Nullable OffsetDateTime sequenceChangedAt,
        @Nullable BigDecimal sequenceBaselineKm,
        @Nullable BigDecimal sequenceResultKm,
        List<ProposalView> proposals) {

    /**
     * One proposal.
     *
     * @param stops      the pending stops in the proposed order
     * @param applicable whether approving it now would apply: pending, the trip on the road and its pending
     *                   stops still exactly these
     */
    @DeclaredNullability
    public record ProposalView(UUID id, StopSequenceProposalStorePort.Status status, @Nullable String proposedByName,
            OffsetDateTime createdAt, long tripVersion, List<ProposedStop> stops, @Nullable BigDecimal distanceKmBefore,
            @Nullable BigDecimal distanceKmAfter, @Nullable Integer windowViolationsBefore,
            @Nullable Integer windowViolationsAfter, @Nullable String decidedByName, @Nullable OffsetDateTime decidedAt,
            @Nullable String decisionReason, boolean applicable) {
    }

    /** One stop of a proposal, with the place's name for display. */
    @DeclaredNullability
    public record ProposedStop(UUID stopId, int sequence, @Nullable String locationName) {
    }
}
