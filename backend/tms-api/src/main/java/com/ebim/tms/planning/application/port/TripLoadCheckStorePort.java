package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.DriverAppVocabulary.LoadCheckOutcome;
import com.ebim.tms.planning.domain.DriverAppVocabulary.LoadDiscrepancyKind;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Where trips' load checks and their lines are kept. Implemented in {@code infrastructure} over JDBC. */
public interface TripLoadCheckStorePort {

    record CheckRow(UUID id, UUID tripId, UUID checkedByAppUserId, String checkedByName,
            LoadCheckOutcome outcome, String notes, String photoStorageKey, String photoContentType,
            OffsetDateTime checkedAt, UUID tripExceptionId, String idempotencyKey) {
    }

    record LineRow(UUID orderId, String orderNumber, UUID orderLineId, String materialCode,
            String materialDescription, String uom, LoadDiscrepancyKind kind, BigDecimal quantity, String reason) {
    }

    record NewCheck(UUID companyId, UUID tripId, UUID checkedByAppUserId, LoadCheckOutcome outcome,
            String notes, String photoStorageKey, String photoContentType, Long photoSizeBytes, String photoChecksum,
            OffsetDateTime checkedAt, UUID tripExceptionId, String idempotencyKey) {
    }

    record NewLine(UUID orderId, UUID orderLineId, LoadDiscrepancyKind kind, BigDecimal quantity,
            String reason) {
    }

    Optional<CheckRow> findByKey(UUID companyId, UUID userId, String key);

    Optional<CheckRow> forTrip(UUID companyId, UUID tripId);

    UUID insert(NewCheck check);

    void insertLine(UUID companyId, UUID checkId, NewLine line);

    List<LineRow> lines(UUID companyId, UUID checkId);

    /**
     * The open LOAD_DISCREPANCY exception of the trip - the one the check just opened, or the identical
     * one already open that {@code TripExceptionService} answered with. Read before the check is
     * inserted, because the check is written once and never updated.
     */
    Optional<UUID> openLoadDiscrepancy(UUID companyId, UUID tripId);

    /** Which of these lines belong to which order: the order line ids of the given orders. */
    List<UUID[]> orderLinePairs(List<UUID> orderIds);
}
