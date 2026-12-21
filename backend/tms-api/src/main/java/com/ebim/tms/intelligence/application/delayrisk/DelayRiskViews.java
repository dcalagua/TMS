package com.ebim.tms.intelligence.application.delayrisk;

import com.ebim.tms.intelligence.application.delayrisk.DelayRiskPredictor.Factor;
import com.ebim.tms.intelligence.domain.delayrisk.DelayRiskCalibration;
import com.ebim.tms.intelligence.domain.delayrisk.RiskBand;
import com.ebim.tms.intelligence.domain.delayrisk.RiskProvenance;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The answers of {@code /intelligence/delay-risk/*} (ADR-036). Informative: none of them moves anything. */
public final class DelayRiskViews {

    private DelayRiskViews() {
    }

    /**
     * The model behind the predictions.
     *
     * @param provenance HISTORY when a fitted model with at least {@code minSamples} stops answers,
     *                   RULE otherwise
     * @param sampleSize served stops the model was fitted on (0 when never fitted)
     * @param baseRate   the share of those that arrived late, or null without a model
     */
    @DeclaredNullability
    public record ModelInfo(RiskProvenance provenance, int sampleSize, int lateCount, @Nullable Double baseRate,
            @Nullable OffsetDateTime fittedAt, @Nullable LocalDate windowFrom, @Nullable LocalDate windowTo,
            int minSamples) {
    }

    /** {@code GET /intelligence/delay-risk/trips}: the day's trips, riskiest first. */
    @DeclaredNullability
    public record TripsView(LocalDate date, OffsetDateTime generatedAt, ModelInfo model, List<TripRisk> trips) {

        public TripsView {
            trips = List.copyOf(trips);
        }
    }

    /**
     * One trip, judged by its riskiest stop still to be served.
     *
     * @param probability          of the worst pending stop arriving after its window; null when no
     *                             pending stop has a window
     * @param runningDelayMinutes  how late the trip runs against its plan now (negative = ahead)
     * @param sampleSize           served stops behind the worst stop's prediction (the model's; 0 under RULE)
     * @param liveEstimate         the running delay comes from the vehicle's last position (ADR-033)
     */
    @DeclaredNullability
    public record TripRisk(UUID tripId, String shipmentNumber, String tripStatus, @Nullable String carrierName,
            @Nullable Double probability, @Nullable RiskBand band, @Nullable Long expectedDelayMinutes,
            @Nullable RiskProvenance provenance, @Nullable Integer sampleSize, @Nullable UUID worstStopId,
            @Nullable Integer worstStopSequence, @Nullable String worstStopName, List<Factor> factors,
            @Nullable Long runningDelayMinutes, boolean liveEstimate, List<StopRisk> stops) {

        public TripRisk {
            factors = List.copyOf(factors);
            stops = List.copyOf(stops);
        }

        /** The same trip-level answer without its per-stop detail (workstream E2, {@code stops=false}). */
        public TripRisk withoutStops() {
            return new TripRisk(tripId, shipmentNumber, tripStatus, carrierName, probability, band,
                    expectedDelayMinutes, provenance, sampleSize, worstStopId, worstStopSequence, worstStopName,
                    factors, runningDelayMinutes, liveEstimate, List.of());
        }
    }

    /**
     * One stop. Only a PENDING stop with a window is predicted; the others carry their status and
     * null risk (served, at the stop, skipped, or without a window to be late for).
     *
     * @param projectedArrivalAt the stamped ETA pushed by the running delay and the historically slow
     *                           legs and long services upstream; null without a stamped ETA
     */
    @DeclaredNullability
    public record StopRisk(UUID stopId, int sequence, @Nullable UUID destinationId, @Nullable String destinationCode,
            @Nullable String destinationName, String executionStatus, @Nullable LocalTime windowStart,
            @Nullable LocalTime windowEnd, @Nullable OffsetDateTime plannedEtaAt,
            @Nullable OffsetDateTime projectedArrivalAt, @Nullable Double probability, @Nullable RiskBand band,
            @Nullable Long expectedDelayMinutes, @Nullable RiskProvenance provenance, @Nullable Integer sampleSize,
            List<Factor> factors) {

        public StopRisk {
            factors = factors == null ? List.of() : List.copyOf(factors);
        }
    }

    /** {@code POST /intelligence/delay-risk/fit}: what the fit learned from. */
    @DeclaredNullability
    public record FitView(OffsetDateTime fittedAt, LocalDate windowFrom, LocalDate windowTo, int sampleSize,
            int lateCount, @Nullable Double baseRate, double lambda, double offset, int destinationsMeasured,
            RiskProvenance provenance, int minSamples) {
    }

    /**
     * {@code GET /intelligence/delay-risk/backtest}: a model fitted only on the days before
     * {@code from}, scoring the stops served between {@code from} and {@code to}.
     */
    @DeclaredNullability
    public record BacktestView(LocalDate from, LocalDate to, LocalDate trainFrom, LocalDate trainTo,
            int trainSampleSize, RiskProvenance provenance, DelayRiskCalibration.Summary calibration) {
    }
}
