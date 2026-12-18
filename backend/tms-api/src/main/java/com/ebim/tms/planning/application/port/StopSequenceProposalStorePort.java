package com.ebim.tms.planning.application.port;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where drivers' stop-sequence proposals are kept ({@code tms.stop_sequence_proposal}, ADR-045). Implemented in
 * {@code infrastructure} over JDBC.
 */
public interface StopSequenceProposalStorePort {

    /** The lifecycle of a proposal. One {@link #PENDING} per trip at most (a partial unique index). */
    enum Status {
        PENDING,
        APPROVED,
        REJECTED,
        /** The driver sent a newer proposal for the same trip. */
        SUPERSEDED
    }

    /** One stored proposal, with the names of the people on it for display. */
    record ProposalRow(UUID id, UUID tripId, long tripVersion, List<UUID> stopIds, Status status,
            UUID proposedBy, String proposedByName, BigDecimal distanceKmBefore, BigDecimal distanceKmAfter,
            Integer windowViolationsBefore, Integer windowViolationsAfter, UUID decidedBy, String decidedByName,
            OffsetDateTime decidedAt, String decisionReason, OffsetDateTime createdAt) {
    }

    /** What a new proposal is made of. */
    record NewProposal(UUID companyId, UUID tripId, long tripVersion, List<UUID> stopIds, UUID proposedBy,
            BigDecimal distanceKmBefore, BigDecimal distanceKmAfter, Integer windowViolationsBefore,
            Integer windowViolationsAfter) {
    }

    /** Records the office's decision on a pending proposal. @return rows changed (0: it was not pending) */
    int decide(UUID companyId, UUID proposalId, Status status, UUID decidedBy, OffsetDateTime at,
            String reason);

    Optional<ProposalRow> find(UUID companyId, UUID tripId, UUID proposalId);

    UUID insert(NewProposal proposal);

    /** The newest proposal of the trip, whatever its status - what the driver last heard about. */
    Optional<ProposalRow> latest(UUID companyId, UUID tripId);

    /** The trip's proposals, newest first. */
    List<ProposalRow> list(UUID companyId, UUID tripId, int limit);

    /** Closes the trip's open proposal, if any, because the driver sent a newer one. @return rows closed */
    int supersedePending(UUID companyId, UUID tripId, OffsetDateTime at);
}
