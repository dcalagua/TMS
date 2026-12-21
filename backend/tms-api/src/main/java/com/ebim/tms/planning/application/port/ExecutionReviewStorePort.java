package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.ExecutionFindingSeverity;
import com.ebim.tms.planning.domain.ExecutionFindingType;
import com.ebim.tms.shared.reference.GeoPoint;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Where trip execution reviews and their findings are kept ({@code tms.trip_execution_review}, ADR-047).
 * Implemented in {@code infrastructure} over JDBC.
 */
public interface ExecutionReviewStorePort {

    record ReviewRow(UUID tripId, String tripStatus, String gpsQuality, int positionCount,
            BigDecimal coveragePct, Integer largestGapMinutes, BigDecimal plannedKm, BigDecimal drivenKm,
            int findingCount, int analysisVersion, OffsetDateTime analyzedAt) {
    }

    record FindingRow(UUID id, UUID tripId, UUID tripStopId, Integer stopSequence, UUID locationId,
            ExecutionFindingType type, ExecutionFindingSeverity severity, OffsetDateTime startedAt,
            OffsetDateTime endedAt,
            BigDecimal durationMinutes, BigDecimal latitude, BigDecimal longitude, Integer distanceM,
            BigDecimal expectedMinutes, BigDecimal actualMinutes, String detail, String shipmentNumber,
            UUID carrierId, UUID driverId) {
    }

    /** A finding to write; {@code detail} already serialised. */
    record NewFinding(UUID tripStopId, UUID locationId, ExecutionFindingType type,
            ExecutionFindingSeverity severity, OffsetDateTime startedAt, OffsetDateTime endedAt,
            BigDecimal durationMinutes, BigDecimal latitude, BigDecimal longitude, Integer distanceM,
            BigDecimal expectedMinutes, BigDecimal actualMinutes, String detail) {
    }

    /** The report's filter, resolved: instants in the company's zone; null fields do not filter. */
    record Filter(UUID companyId, OffsetDateTime from, OffsetDateTime before, ExecutionFindingType type,
            UUID carrierId, UUID driverId, UUID locationId) {
    }

    /** Trips that left in the window, per carrier or driver: how many, how many reviewed, how many with findings. */
    record TripTotals(UUID keyId, long trips, long reviewedTrips, long tripsWithFindings) {
    }

    /** Findings of the window per carrier or driver and type, with the minutes they cost. */
    record TypeTotals(UUID keyId, ExecutionFindingType type, long count, BigDecimal minutesLost) {
    }

    /** One visit to a destination: when, how long, and where the phone was at «Llegué». */
    record Visit(UUID locationId, OffsetDateTime arrivedAt, OffsetDateTime departedAt, BigDecimal latitude,
            BigDecimal longitude) {
    }

    /** Where the phone was when «Llegué» was pressed at each stop of the trip (V75), the latest per stop. */
    Map<UUID, GeoPoint> arrivalPositions(UUID companyId, UUID tripId);

    /** The one cross-tenant question, asked on the owner connection: which companies have trips to review. */
    List<UUID> companiesWithTripsToReview(OffsetDateTime since, int version);

    long findingsCount(Filter filter);

    List<FindingRow> findingsOf(UUID companyId, UUID tripId);

    List<FindingRow> findingsPage(Filter filter, int limit, long offset);

    /** Replaces the trip's review and its findings as a whole, in the caller's transaction. */
    void replace(UUID companyId, ReviewRow review, List<NewFinding> findings);

    Optional<ReviewRow> review(UUID companyId, UUID tripId);

    List<TripTotals> tripTotals(UUID companyId, OffsetDateTime from, OffsetDateTime before, boolean byDriver);

    List<UUID> tripsToReview(UUID companyId, OffsetDateTime since, int version, int limit);

    List<TypeTotals> typeTotals(UUID companyId, OffsetDateTime from, OffsetDateTime before, boolean byDriver);

    List<Visit> visits(UUID companyId, OffsetDateTime from, OffsetDateTime before);
}
