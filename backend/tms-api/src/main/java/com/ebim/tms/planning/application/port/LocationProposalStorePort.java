package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.DriverAppVocabulary.LocationProposalStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where drivers' location proposals are kept, for the office to review. Implemented in {@code infrastructure} over
 * JDBC.
 */
public interface LocationProposalStorePort {

    record ProposalRow(UUID id, UUID locationId, String locationCode, String locationName,
            String locationAddress, BigDecimal currentLatitude, BigDecimal currentLongitude, UUID tripId,
            String shipmentNumber, UUID tripStopId, Integer stopSequence, String proposedByName,
            BigDecimal latitude, BigDecimal longitude, BigDecimal accuracyM, BigDecimal previousLatitude,
            BigDecimal previousLongitude, String note, OffsetDateTime capturedAt, LocationProposalStatus status,
            String reviewedByName, OffsetDateTime reviewedAt, String reviewNote, OffsetDateTime createdAt,
            UUID proposedByAppUserId, String idempotencyKey) {
    }

    record NewProposal(UUID companyId, UUID locationId, UUID tripId, UUID tripStopId, UUID proposedBy,
            BigDecimal latitude, BigDecimal longitude, BigDecimal accuracyM, BigDecimal previousLatitude,
            BigDecimal previousLongitude, String note, OffsetDateTime capturedAt, String idempotencyKey) {
    }

    Optional<ProposalRow> find(UUID companyId, UUID id);

    Optional<ProposalRow> findByKey(UUID companyId, UUID userId, String key);

    List<ProposalRow> forTrip(UUID companyId, UUID tripId);

    UUID insert(NewProposal proposal);

    List<ProposalRow> list(UUID companyId, LocationProposalStatus status, int limit);

    /** Takes the row lock, so two reviewers deciding the same proposal at once serialise. */
    Optional<LocationProposalStatus> lockStatus(UUID companyId, UUID id);

    void review(UUID companyId, UUID id, LocationProposalStatus status, UUID reviewer, OffsetDateTime at,
            String note);
}
