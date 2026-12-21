package com.ebim.tms.intelligence.application.hub;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * {@code GET /intelligence/value} (ADR-035 addendum "AI hub"): what TMS and its AI saved over a range,
 * computed deterministically from the company's own data. Every metric carries the inputs its formula
 * used, so the screen can print «¿Cómo se calcula?» with the very numbers behind it, and says whether
 * an assumption (rather than a measurement) is part of it.
 */
public final class AiValueViews {

    private AiValueViews() {
    }

    /** Where a cost per kilometre came from. */
    public enum CostPerKmSource {
        /** The company typed it on the assumptions (an assumption). */
        SETTING,
        /** Averaged from the own-fleet cost profiles: fuel + maintenance + depreciation per km. */
        OWN_FLEET_PROFILES,
        /** Neither: kilometres are shown, money is not. */
        NONE
    }

    /** What a metric's value is measured in. */
    public enum ValueUnit { KM, KG_CO2E, HOURS, COUNT, MONEY, RATING }

    /** How the trend is bucketed: by ISO week up to 92 days, by month beyond. */
    public enum Bucketing { WEEK, MONTH }

    /**
     * @param totalMoney money of every available metric expressed in {@code currency}, added
     * @param totalHours office hours saved (planning, documents, order readings) - an estimate
     * @param otherCurrencyRecovered recovered invoice amounts in currencies other than {@code currency};
     *     TMS holds no exchange rates, so they are shown apart and never added
     */
    @DeclaredNullability
    public record ValueReportView(
            LocalDate from,
            LocalDate to,
            String currency,
            Bucketing bucketing,
            OffsetDateTime generatedAt,
            AiValueAssumptionsView assumptions,
            CostPerKmView costPerKm,
            List<ValueMetric> metrics,
            BigDecimal totalMoney,
            BigDecimal totalHours,
            Map<String, BigDecimal> otherCurrencyRecovered,
            List<TrendPoint> trend,
            List<OmittedMetric> omitted) {

        public ValueReportView {
            metrics = List.copyOf(metrics);
            otherCurrencyRecovered = Map.copyOf(otherCurrencyRecovered);
            trend = List.copyOf(trend);
            omitted = List.copyOf(omitted);
        }
    }

    /** @param profiles own-fleet profiles averaged, 0 unless the source is {@code OWN_FLEET_PROFILES} */
    @DeclaredNullability
    public record CostPerKmView(@Nullable BigDecimal value, String currency, CostPerKmSource source, int profiles) {
    }

    /**
     * One tile.
     *
     * @param code what it measures (KM_SAVED, OPTIMIZATION_SAVINGS, CO2_AVOIDED, PLANNING_HOURS_SAVED,
     *     INVOICE_RECOVERED, DOCUMENTS_READ, ORDER_INTAKES, CUSTOMER_SATISFACTION)
     * @param available false when the caller may not read the source or the source has nothing to say
     * @param unavailableReason NO_PERMISSION, NO_COST_PER_KM, NO_EMISSION_FACTOR, NO_SURVEYS, or null
     * @param value the measured quantity in {@code unit}
     * @param unit KM, KG_CO2E, HOURS, COUNT, MONEY, RATING
     * @param money what the quantity is worth in {@code currency}, or null when not priced
     * @param assumption true when an assumption of the company (not a measurement) is part of it
     * @param inputs the numbers the formula used, by name - printed by «¿Cómo se calcula?»
     */
    @DeclaredNullability
    public record ValueMetric(
            String code,
            boolean available,
            @Nullable String unavailableReason,
            @Nullable BigDecimal value,
            ValueUnit unit,
            @Nullable BigDecimal money,
            @Nullable String currency,
            boolean assumption,
            Map<String, Object> inputs) {

        public ValueMetric {
            inputs = inputs == null ? Map.of() : java.util.Collections.unmodifiableMap(
                    new java.util.LinkedHashMap<>(inputs));
        }
    }

    /**
     * One bucket of the trend. Money is in the report's currency only.
     *
     * @param satisfactionAverage null when nobody rated a delivery in the bucket (or no permission)
     */
    @DeclaredNullability
    public record TrendPoint(
            LocalDate start,
            LocalDate end,
            BigDecimal kmSaved,
            @Nullable BigDecimal optimizationMoney,
            @Nullable BigDecimal recoveredMoney,
            @Nullable BigDecimal laborMoney,
            BigDecimal hoursSaved,
            BigDecimal co2Kg,
            @Nullable BigDecimal satisfactionAverage,
            long surveys) {
    }

    /** A number the page deliberately does not show, and why. */
    @DeclaredNullability
    public record OmittedMetric(String code, String reason) {
    }
}
