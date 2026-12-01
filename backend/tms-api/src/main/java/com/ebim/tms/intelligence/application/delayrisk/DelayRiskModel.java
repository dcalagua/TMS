package com.ebim.tms.intelligence.application.delayrisk;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;

/**
 * A company's fitted delay model (ADR-036): counts, smoothed rates and two scalars, stored whole in
 * {@code tms.delay_risk_model.model_json} (V84). Ids as text, never names.
 *
 * <h2>The score</h2>
 * <pre>
 *   p0        = (late + 0.5) / (n + 1)                          base lateness rate
 *   rate(f,v) = (late_fv + k * p0) / (n_fv + k)                 smoothed towards p0 (k = priorStrength)
 *   woe(f,v)  = logit(rate(f,v)) - logit(p0)                    weight of evidence
 *   logit(p)  = logit(p0) + offset + lambda * sum_f woe(f, v_f)
 * </pre>
 * A value seen a handful of times barely moves the score (its rate stays near p0); a value never
 * seen does not move it at all. {@code lambda} and {@code offset} are fitted by maximising the
 * leave-one-out likelihood, which is what keeps correlated features (carrier, carrier x zone,
 * destination) from being counted twice.
 *
 * @param version          {@link #CURRENT_VERSION} when written by this code; anything else is ignored
 * @param sampleSize       served stops with a window and an arrival the fit used
 * @param lateCount        of those, arrived after the window closed
 * @param priorStrength    {@code k}: how many pseudo-observations of the base rate each value starts with
 * @param meanMinutesLate  mean minutes past the window of the late ones (0 when none)
 * @param cells            feature name -> value key -> counts
 * @param destinations     destination id -> historical leg and service statistics
 * @param carrierLateness  carrier key -> late stops and the sum of their minutes past the window
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DelayRiskModel(
        int version,
        OffsetDateTime fittedAt,
        LocalDate windowFrom,
        LocalDate windowTo,
        int sampleSize,
        int lateCount,
        double priorStrength,
        double lambda,
        double offset,
        double meanMinutesLate,
        Map<String, Map<String, Cell>> cells,
        Map<String, SegmentStats> destinations,
        Map<String, Lateness> carrierLateness) {

    /** Bumped whenever the features or the JSON shape change; an older row is not used. */
    public static final int CURRENT_VERSION = 1;

    public DelayRiskModel {
        cells = cells == null ? Map.of() : Map.copyOf(cells);
        destinations = destinations == null ? Map.of() : Map.copyOf(destinations);
        carrierLateness = carrierLateness == null ? Map.of() : Map.copyOf(carrierLateness);
    }

    /** The smoothed base rate. */
    public double baseRate() {
        return (lateCount + 0.5) / (sampleSize + 1.0);
    }

    /** The counts behind one feature value, or {@code null} when it was never seen. */
    public Cell cell(DelayRiskFeature feature, String value) {
        Map<String, Cell> byValue = cells.get(feature.name());
        return byValue == null || value == null ? null : byValue.get(value);
    }

    /** Stops seen with a value, and how many of them were late. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Cell(int n, int late) {

        public double rate() {
            return n == 0 ? 0 : (double) late / n;
        }
    }

    /**
     * What history says about one destination.
     *
     * @param legs           legs measured (planned and actual both known)
     * @param legRatio       median of actual / planned leg minutes; 1 means as planned
     * @param services       service times measured
     * @param serviceMinutes median minutes between arrival and departure
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SegmentStats(int legs, double legRatio, int services, double serviceMinutes) {
    }

    /** Late stops and the sum of their minutes past the window. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Lateness(int late, double minutes) {
    }
}
