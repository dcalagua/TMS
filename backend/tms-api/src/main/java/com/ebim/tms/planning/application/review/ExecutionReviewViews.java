package com.ebim.tms.planning.application.review;

import com.ebim.tms.planning.application.review.ExecutionReviewAnalyzer.GpsQuality;
import com.ebim.tms.planning.domain.ExecutionFindingSeverity;
import com.ebim.tms.planning.domain.ExecutionFindingType;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What the execution review answers (ADR-047). Field names are the API contract. */
public final class ExecutionReviewViews {

    private ExecutionReviewViews() {
    }

    /**
     * One trip's review.
     *
     * @param provisional computed for this answer and not stored: the trip is still on the road, or it
     *     completed and the background review has not stored it yet
     */
    @DeclaredNullability
    public record TripReview(UUID tripId, String shipmentNumber, TripStatus tripStatus, boolean provisional,
            OffsetDateTime analyzedAt, Gps gps, @Nullable BigDecimal plannedKm, @Nullable BigDecimal drivenKm,
            List<Finding> findings) {
    }

    /** How well the positions cover the trip: {@code COMPLETE} (>= 70 %), {@code PARTIAL}, {@code NONE}. */
    @DeclaredNullability
    public record Gps(GpsQuality quality, int positionCount, @Nullable BigDecimal coveragePct,
            @Nullable Integer largestGapMinutes) {
    }

    @DeclaredNullability
    public record Finding(@Nullable UUID id, ExecutionFindingType type, ExecutionFindingSeverity severity,
            @Nullable UUID stopId, @Nullable Integer stopSequence, @Nullable UUID locationId,
            @Nullable String locationName, OffsetDateTime startedAt, @Nullable OffsetDateTime endedAt,
            @Nullable BigDecimal durationMinutes, @Nullable BigDecimal latitude, @Nullable BigDecimal longitude,
            @Nullable Integer distanceM, @Nullable BigDecimal expectedMinutes, @Nullable BigDecimal actualMinutes,
            Map<String, Object> detail) {
    }

    /** A finding in the company-wide list, with its trip and who ran it. */
    @DeclaredNullability
    public record FindingRow(UUID id, ExecutionFindingType type, ExecutionFindingSeverity severity,
            @Nullable UUID stopId, @Nullable Integer stopSequence, @Nullable UUID locationId,
            @Nullable String locationName, OffsetDateTime startedAt, @Nullable OffsetDateTime endedAt,
            @Nullable BigDecimal durationMinutes, @Nullable BigDecimal latitude, @Nullable BigDecimal longitude,
            @Nullable Integer distanceM, @Nullable BigDecimal expectedMinutes, @Nullable BigDecimal actualMinutes,
            Map<String, Object> detail, UUID tripId, String shipmentNumber, @Nullable UUID carrierId,
            @Nullable String carrierName, @Nullable UUID driverId, @Nullable String driverName) {
    }

    /**
     * One carrier or driver (or the totals) over the window.
     *
     * @param minutesLost unplanned stops, slow movement, late departures and the part of each customer wait
     *     beyond the planned service time
     */
    @DeclaredNullability
    public record SummaryRow(@Nullable UUID id, @Nullable String name, long trips, long reviewedTrips,
            long tripsWithFindings, Map<ExecutionFindingType, Long> countsByType, BigDecimal minutesLost) {
    }

    @DeclaredNullability
    public record Summary(List<SummaryRow> rows, SummaryRow totals) {
    }

    /**
     * One destination over the window.
     *
     * @param medianDistanceM median distance between «Llegué» and the stored location, over measured visits
     * @param suggestedLatitude where «Llegué» is typically pressed, when the stored location looks wrong
     *     (at least two measured visits and a median beyond the mismatch threshold); null otherwise
     */
    @DeclaredNullability
    public record LocationRow(UUID locationId, @Nullable String code, @Nullable String name,
            @Nullable BigDecimal latitude, @Nullable BigDecimal longitude, int visits, int measuredVisits,
            @Nullable Integer medianDistanceM, int mismatchVisits, @Nullable BigDecimal suggestedLatitude,
            @Nullable BigDecimal suggestedLongitude, @Nullable Integer plannedServiceMinutes,
            @Nullable BigDecimal averageServiceMinutes) {
    }
}
