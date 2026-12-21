package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.TripExceptionType;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The driver scorecard (ADR-041 section 2): per driver, and rolled up per carrier, how the deliveries
 * went over a range of operating days. Percentages are 0-100 with one decimal, and null when nothing
 * was measured - never 0 %.
 *
 * @param codVisible whether the caller may read cash-on-delivery figures ({@code settlement.invoice:read});
 *     without it every {@code cod} is null
 */
@DeclaredNullability
public record DriverScorecardView(LocalDate from, LocalDate to, long days, OffsetDateTime generatedAt,
        boolean codVisible, List<DriverRow> drivers, List<CarrierRollup> carriers) {

    /**
     * One driver.
     *
     * @param carrierId the driver's carrier, null for the company's own staff
     * @param arrivalsOnTime arrivals not after the stop's window end
     * @param windowsHit arrivals inside the window (neither early nor late)
     * @param failed REJECTED and FAILED results; NOT_ATTEMPTED is apart
     * @param podComplete handovers with a photo and a signature
     * @param plannedKm the optimiser's planned km of the trips measured both ways (V78)
     * @param drivenKm the same trips' km drawn by their positions; null without positions
     * @param kmDeviationPercent driven against planned, in percent above (positive) or below
     * @param score the mean of the available rates (on time, in window, delivery success, POD
     *     completeness, survey as a percentage); null when none could be measured
     */
    @DeclaredNullability
    public record DriverRow(UUID driverId, @Nullable String driverCode, @Nullable String driverName,
            @Nullable UUID carrierId, @Nullable String carrierName, long trips, long stops, long arrivalsMeasured,
            long arrivalsOnTime, @Nullable BigDecimal onTimePercent, long windowsMeasured, long windowsHit,
            @Nullable BigDecimal inWindowPercent, long deliveries, long delivered, long partial, long failed,
            long notAttempted, @Nullable BigDecimal deliverySuccessPercent, List<FailureReasonCount> failureReasons,
            long loadChecks, long loadChecksWithDiscrepancy, long loadDiscrepancyLines, long podHandovers,
            long podWithPhoto, long podWithSignature, long podComplete, @Nullable BigDecimal podCompletePercent,
            long surveys, @Nullable BigDecimal surveyAverage, long kmTripsMeasured, @Nullable BigDecimal plannedKm,
            @Nullable BigDecimal drivenKm, @Nullable BigDecimal kmDeviationPercent, @Nullable List<CodFigure> cod,
            @Nullable BigDecimal score, @Nullable Integer rank) {
    }

    /** How often a failed stop's incident was of this type. */
    @DeclaredNullability
    public record FailureReasonCount(TripExceptionType reason, long count) {
    }

    /** Cash on delivery of the driver's trips in one currency: covered minus due is the difference. */
    @DeclaredNullability
    public record CodFigure(String currency, long orders, BigDecimal due, BigDecimal covered, BigDecimal difference) {
    }

    /** The same rates over every driver of a carrier (null carrier = own fleet). */
    @DeclaredNullability
    public record CarrierRollup(@Nullable UUID carrierId, @Nullable String carrierName, long drivers, long trips,
            long stops, @Nullable BigDecimal onTimePercent, @Nullable BigDecimal inWindowPercent,
            @Nullable BigDecimal deliverySuccessPercent, @Nullable BigDecimal podCompletePercent,
            @Nullable BigDecimal surveyAverage, @Nullable BigDecimal score) {
    }

    /** The drill-down: one driver's trips in the range, newest first. */
    @DeclaredNullability
    public record TripsView(UUID driverId, @Nullable String driverName, LocalDate from, LocalDate to, boolean truncated,
            List<TripRow> trips) {
    }

    /** One trip of the drill-down. */
    @DeclaredNullability
    public record TripRow(UUID tripId, String shipmentNumber, LocalDate planningDate, TripStatus status, long stops,
            long arrivalsMeasured, long arrivalsOnTime, long delivered, long partial, long failed, long podHandovers,
            long podComplete, @Nullable BigDecimal plannedKm, @Nullable BigDecimal drivenKm,
            @Nullable BigDecimal surveyAverage, boolean loadDiscrepancy) {
    }
}
