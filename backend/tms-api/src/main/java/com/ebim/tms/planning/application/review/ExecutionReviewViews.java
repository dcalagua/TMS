package com.ebim.tms.planning.application.review;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
    public record TripReview(UUID tripId, String shipmentNumber, String tripStatus, boolean provisional,
            OffsetDateTime analyzedAt, Gps gps, BigDecimal plannedKm, BigDecimal drivenKm, List<Finding> findings) {
    }

    /** How well the positions cover the trip: {@code COMPLETE} (>= 70 %), {@code PARTIAL}, {@code NONE}. */
    public record Gps(String quality, int positionCount, BigDecimal coveragePct, Integer largestGapMinutes) {
    }

    public record Finding(UUID id, String type, String severity, UUID stopId, Integer stopSequence, UUID locationId,
            String locationName, OffsetDateTime startedAt, OffsetDateTime endedAt, BigDecimal durationMinutes,
            BigDecimal latitude, BigDecimal longitude, Integer distanceM, BigDecimal expectedMinutes,
            BigDecimal actualMinutes, Map<String, Object> detail) {
    }

    /** A finding in the company-wide list, with its trip and who ran it. */
    public record FindingRow(UUID id, String type, String severity, UUID stopId, Integer stopSequence, UUID locationId,
            String locationName, OffsetDateTime startedAt, OffsetDateTime endedAt, BigDecimal durationMinutes,
            BigDecimal latitude, BigDecimal longitude, Integer distanceM, BigDecimal expectedMinutes,
            BigDecimal actualMinutes, Map<String, Object> detail, UUID tripId, String shipmentNumber, UUID carrierId,
            String carrierName, UUID driverId, String driverName) {
    }

    /**
     * One carrier or driver (or the totals) over the window.
     *
     * @param minutesLost unplanned stops, slow movement, late departures and the part of each customer wait
     *     beyond the planned service time
     */
    public record SummaryRow(UUID id, String name, long trips, long reviewedTrips, long tripsWithFindings,
            Map<String, Long> countsByType, BigDecimal minutesLost) {
    }

    public record Summary(List<SummaryRow> rows, SummaryRow totals) {
    }

    /**
     * One destination over the window.
     *
     * @param medianDistanceM median distance between «Llegué» and the stored location, over measured visits
     * @param suggestedLatitude where «Llegué» is typically pressed, when the stored location looks wrong
     *     (at least two measured visits and a median beyond the mismatch threshold); null otherwise
     */
    public record LocationRow(UUID locationId, String code, String name, BigDecimal latitude, BigDecimal longitude,
            int visits, int measuredVisits, Integer medianDistanceM, int mismatchVisits, BigDecimal suggestedLatitude,
            BigDecimal suggestedLongitude, Integer plannedServiceMinutes, BigDecimal averageServiceMinutes) {
    }
}
