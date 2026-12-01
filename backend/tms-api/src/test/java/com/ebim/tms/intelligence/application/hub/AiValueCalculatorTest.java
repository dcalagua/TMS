package com.ebim.tms.intelligence.application.hub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import com.ebim.tms.intelligence.application.hub.AiValueCalculator.AiReadDay;
import com.ebim.tms.intelligence.application.hub.AiValueCalculator.Facts;
import com.ebim.tms.intelligence.application.hub.AiValueCalculator.OptimizationDay;
import com.ebim.tms.intelligence.application.hub.AiValueCalculator.RecoveryBucket;
import com.ebim.tms.intelligence.application.hub.AiValueCalculator.SatisfactionBucket;
import com.ebim.tms.intelligence.application.hub.AiValueCalculator.SatisfactionTotal;
import com.ebim.tms.intelligence.application.hub.AiValueViews.Bucketing;
import com.ebim.tms.intelligence.application.hub.AiValueViews.CostPerKmSource;
import com.ebim.tms.intelligence.application.hub.AiValueViews.CostPerKmView;
import com.ebim.tms.intelligence.application.hub.AiValueViews.ValueMetric;
import com.ebim.tms.intelligence.application.hub.AiValueViews.ValueReportView;
import com.ebim.tms.shared.api.InvalidRequestException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** The formulas of «Valor generado» on fixed fixtures: every number is checked by hand below. */
class AiValueCalculatorTest {

    private static final LocalDate FROM = LocalDate.of(2026, 11, 2); // a Monday
    private static final LocalDate TO = LocalDate.of(2026, 11, 15); // the Sunday after next
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-11-30T12:00:00-05:00");

    private static final CostPerKmView COST_2_50 = new CostPerKmView(new BigDecimal("2.50"), "PEN",
            CostPerKmSource.OWN_FLEET_PROFILES, 2);
    private static final CostPerKmView NO_COST = new CostPerKmView(null, "PEN", CostPerKmSource.NONE, 0);

    /**
     * Week 1: 2 optimised trips, 100 -> 80 km each (40 km saved), vehicle factor 0.8 kg/km.
     * Week 2: 1 optimised trip, 50 -> 40 km (10 km saved), vehicle without a factor.
     */
    private static List<OptimizationDay> optimization() {
        return List.of(
                new OptimizationDay(LocalDate.of(2026, 11, 3), 2, new BigDecimal("200"), new BigDecimal("160"),
                        new BigDecimal("40"), new BigDecimal("0.8")),
                new OptimizationDay(LocalDate.of(2026, 11, 10), 1, new BigDecimal("50"), new BigDecimal("40"),
                        new BigDecimal("10"), null));
    }

    private static List<RecoveryBucket> recovery() {
        return List.of(
                new RecoveryBucket(FROM, "PEN", new BigDecimal("500.00"), new BigDecimal("300.00"), 3),
                new RecoveryBucket(LocalDate.of(2026, 11, 9), "PEN", new BigDecimal("100.00"), new BigDecimal("100.00"), 1),
                new RecoveryBucket(LocalDate.of(2026, 11, 9), "USD", new BigDecimal("80.00"), new BigDecimal("80.00"), 1));
    }

    private static List<AiReadDay> reads() {
        return List.of(new AiReadDay(LocalDate.of(2026, 11, 4), 6, 3), new AiReadDay(LocalDate.of(2026, 11, 12), 6, 0));
    }

    private static List<SatisfactionBucket> satisfaction() {
        return List.of(new SatisfactionBucket(FROM, 4, new BigDecimal("3.5")),
                new SatisfactionBucket(LocalDate.of(2026, 11, 9), 6, new BigDecimal("4.5")));
    }

    private static Facts allFacts() {
        return new Facts(optimization(), recovery(), reads(), satisfaction(),
                new SatisfactionTotal(10, new BigDecimal("4.1"), 30));
    }

    private static ValueMetric metric(ValueReportView report, String code) {
        return report.metrics().stream().filter(metric -> metric.code().equals(code)).findFirst().orElseThrow();
    }

    @Nested
    @DisplayName("buckets")
    class Buckets {

        @Test
        @DisplayName("up to 92 days the trend is weekly, Monday to Sunday, clipped to the range")
        void weekly() {
            List<LocalDate[]> buckets = AiValueCalculator.buckets(LocalDate.of(2026, 11, 4), LocalDate.of(2026, 11, 18),
                    AiValueCalculator.bucketing(LocalDate.of(2026, 11, 4), LocalDate.of(2026, 11, 18)));
            assertThat(buckets).hasSize(3);
            assertThat(buckets.get(0)).containsExactly(LocalDate.of(2026, 11, 4), LocalDate.of(2026, 11, 8));
            assertThat(buckets.get(1)).containsExactly(LocalDate.of(2026, 11, 9), LocalDate.of(2026, 11, 15));
            assertThat(buckets.get(2)).containsExactly(LocalDate.of(2026, 11, 16), LocalDate.of(2026, 11, 18));
        }

        @Test
        @DisplayName("beyond 92 days it is monthly")
        void monthly() {
            LocalDate from = LocalDate.of(2026, 6, 15);
            LocalDate to = LocalDate.of(2026, 11, 30);
            assertThat(AiValueCalculator.bucketing(from, to)).isEqualTo(Bucketing.MONTH);
            List<LocalDate[]> buckets = AiValueCalculator.buckets(from, to, Bucketing.MONTH);
            assertThat(buckets).hasSize(6);
            assertThat(buckets.get(0)).containsExactly(from, LocalDate.of(2026, 6, 30));
            assertThat(buckets.get(5)).containsExactly(LocalDate.of(2026, 11, 1), to);
        }
    }

    @Test
    @DisplayName("route optimisation: 50 km saved, x 2.50/km = 125.00; CO2 only for the km with a factor")
    void optimisation() {
        ValueReportView report = AiValueCalculator.compute(FROM, TO, AiValueAssumptions.defaults(), COST_2_50,
                allFacts(), NOW);

        ValueMetric km = metric(report, "KM_SAVED");
        assertThat(km.value()).isEqualByComparingTo("50.0");
        assertThat(km.inputs()).containsEntry("trips", 3L);
        assertThat((BigDecimal) km.inputs().get("baselineKm")).isEqualByComparingTo("250.0");
        assertThat((BigDecimal) km.inputs().get("resultKm")).isEqualByComparingTo("200.0");
        assertThat(km.assumption()).isFalse();

        ValueMetric money = metric(report, "OPTIMIZATION_SAVINGS");
        assertThat(money.available()).isTrue();
        assertThat(money.money()).isEqualByComparingTo("125.00");
        assertThat(money.assumption()).as("cost from the company's own profiles is not an assumption").isFalse();

        ValueMetric co2 = metric(report, "CO2_AVOIDED");
        assertThat(co2.value()).as("40 km x 0.8").isEqualByComparingTo("32.0");
        assertThat((BigDecimal) co2.inputs().get("kmWithoutFactor")).isEqualByComparingTo("10.0");
        assertThat(co2.assumption()).isFalse();
    }

    @Test
    @DisplayName("a fallback emission factor covers the km without one, and marks the figure as an assumption")
    void fallbackFactor() {
        AiValueAssumptions assumptions = new AiValueAssumptions(null, "PEN", null, null, null, null,
                new BigDecimal("1.0"), null, null);
        ValueMetric co2 = metric(AiValueCalculator.compute(FROM, TO, assumptions, COST_2_50, allFacts(), NOW),
                "CO2_AVOIDED");
        assertThat(co2.value()).as("40 x 0.8 + 10 x 1.0").isEqualByComparingTo("42.0");
        assertThat(co2.assumption()).isTrue();
    }

    @Test
    @DisplayName("without a cost per km, km are shown and money is unavailable - never zero")
    void noCostPerKm() {
        ValueReportView report = AiValueCalculator.compute(FROM, TO, AiValueAssumptions.defaults(), NO_COST,
                allFacts(), NOW);
        ValueMetric money = metric(report, "OPTIMIZATION_SAVINGS");
        assertThat(money.available()).isFalse();
        assertThat(money.unavailableReason()).isEqualTo("NO_COST_PER_KM");
        assertThat(money.money()).isNull();
        assertThat(report.trend()).allSatisfy(point -> assertThat(point.optimizationMoney()).isNull());
    }

    @Test
    @DisplayName("hours: 3 trips x 10 min + 12 documents x 5 min + 3 readings x 4 min = 102 min = 1.7 h")
    void hours() {
        ValueReportView report = AiValueCalculator.compute(FROM, TO, AiValueAssumptions.defaults(), COST_2_50,
                allFacts(), NOW);
        assertThat(metric(report, "PLANNING_HOURS_SAVED").value()).isEqualByComparingTo("0.5");
        assertThat(metric(report, "DOCUMENTS_READ").value()).isEqualByComparingTo("12");
        assertThat(metric(report, "DOCUMENTS_READ").inputs().get("hours")).isEqualTo(new BigDecimal("1.0"));
        assertThat(metric(report, "ORDER_INTAKES").value()).isEqualByComparingTo("3");
        assertThat(report.totalHours()).isEqualByComparingTo("1.7");
        assertThat(metric(report, "PLANNING_HOURS_SAVED").assumption()).isTrue();
        assertThat(metric(report, "PLANNING_HOURS_SAVED").money()).as("no labour cost: hours only").isNull();
    }

    @Test
    @DisplayName("with a labour cost the hours are priced and added to the total")
    void pricedHours() {
        AiValueAssumptions assumptions = new AiValueAssumptions(null, "PEN", null, null, null, new BigDecimal("20"),
                null, null, null);
        ValueReportView report = AiValueCalculator.compute(FROM, TO, assumptions, COST_2_50, allFacts(), NOW);
        assertThat(metric(report, "PLANNING_HOURS_SAVED").money()).isEqualByComparingTo("10.00"); // 0.5 h x 20
        assertThat(metric(report, "DOCUMENTS_READ").money()).isEqualByComparingTo("20.00"); // 1.0 h x 20
        assertThat(metric(report, "ORDER_INTAKES").money()).isEqualByComparingTo("4.00"); // 0.2 h x 20
        // 125 (km) + 400 (recovered PEN) + 10 + 20 + 4
        assertThat(report.totalMoney()).isEqualByComparingTo("559.00");
    }

    @Test
    @DisplayName("recovered invoice money: only the report currency is added; others are shown apart")
    void recovered() {
        ValueReportView report = AiValueCalculator.compute(FROM, TO, AiValueAssumptions.defaults(), COST_2_50,
                allFacts(), NOW);
        ValueMetric recovered = metric(report, "INVOICE_RECOVERED");
        assertThat(recovered.money()).isEqualByComparingTo("400.00");
        assertThat(recovered.inputs()).containsEntry("invoicesWithDiscrepancy", 5L);
        assertThat((BigDecimal) recovered.inputs().get("observed")).isEqualByComparingTo("600.00");
        assertThat(report.otherCurrencyRecovered()).containsOnlyKeys("USD");
        assertThat(report.otherCurrencyRecovered().get("USD")).isEqualByComparingTo("80.00");
        // 125 + 400; hours are not priced
        assertThat(report.totalMoney()).isEqualByComparingTo("525.00");
    }

    @Test
    @DisplayName("the trend splits each figure into its week")
    void trend() {
        ValueReportView report = AiValueCalculator.compute(FROM, TO, AiValueAssumptions.defaults(), COST_2_50,
                allFacts(), NOW);
        assertThat(report.bucketing()).isEqualTo(Bucketing.WEEK);
        assertThat(report.trend()).hasSize(2);
        assertThat(report.trend().get(0).kmSaved()).isEqualByComparingTo("40.0");
        assertThat(report.trend().get(0).optimizationMoney()).isEqualByComparingTo("100.00");
        assertThat(report.trend().get(0).recoveredMoney()).isEqualByComparingTo("300.00");
        assertThat(report.trend().get(0).co2Kg()).isEqualByComparingTo("32.0");
        assertThat(report.trend().get(0).satisfactionAverage()).isEqualByComparingTo("3.5");
        assertThat(report.trend().get(1).kmSaved()).isEqualByComparingTo("10.0");
        assertThat(report.trend().get(1).recoveredMoney()).as("PEN only").isEqualByComparingTo("100.00");
        assertThat(report.trend().get(1).hoursSaved()).as("1 x 10 + 6 x 5 = 40 min").isEqualByComparingTo("0.7");
    }

    @Test
    @DisplayName("satisfaction: the range average with the first and last week's averages")
    void satisfactionMetric() {
        ValueMetric metric = metric(AiValueCalculator.compute(FROM, TO, AiValueAssumptions.defaults(), COST_2_50,
                allFacts(), NOW), "CUSTOMER_SATISFACTION");
        assertThat(metric.value()).isEqualByComparingTo("4.1");
        assertThat(metric.inputs()).containsEntry("surveys", 10L).containsEntry("score", 30);
        assertThat((BigDecimal) metric.inputs().get("firstAverage")).isEqualByComparingTo("3.5");
        assertThat((BigDecimal) metric.inputs().get("lastAverage")).isEqualByComparingTo("4.5");
    }

    @Test
    @DisplayName("a family the caller may not read is unavailable with NO_PERMISSION, not zero")
    void noPermission() {
        ValueReportView report = AiValueCalculator.compute(FROM, TO, AiValueAssumptions.defaults(), COST_2_50,
                new Facts(null, null, reads(), null, null), NOW);
        for (String code : List.of("KM_SAVED", "OPTIMIZATION_SAVINGS", "CO2_AVOIDED", "PLANNING_HOURS_SAVED",
                "INVOICE_RECOVERED", "CUSTOMER_SATISFACTION")) {
            assertThat(metric(report, code).available()).as(code).isFalse();
            assertThat(metric(report, code).unavailableReason()).as(code).isEqualTo("NO_PERMISSION");
        }
        assertThat(metric(report, "DOCUMENTS_READ").available()).isTrue();
        assertThat(report.totalMoney()).isEqualByComparingTo("0.00");
        assertThat(report.trend()).allSatisfy(point -> {
            assertThat(point.recoveredMoney()).isNull();
            assertThat(point.optimizationMoney()).isNull();
        });
    }

    @Test
    @DisplayName("no ratings in the range is NO_SURVEYS; late deliveries avoided are always omitted")
    void noSurveysAndOmitted() {
        ValueReportView report = AiValueCalculator.compute(FROM, TO, AiValueAssumptions.defaults(), COST_2_50,
                new Facts(List.of(), List.of(), List.of(), List.of(), new SatisfactionTotal(0, null, null)), NOW);
        assertThat(metric(report, "CUSTOMER_SATISFACTION").unavailableReason()).isEqualTo("NO_SURVEYS");
        assertThat(metric(report, "KM_SAVED").value()).isEqualByComparingTo("0");
        assertThat(metric(report, "CO2_AVOIDED").available()).as("nothing saved, nothing to price").isTrue();
        assertThat(report.omitted()).extracting(AiValueViews.OmittedMetric::code)
                .containsExactly("LATE_DELIVERIES_AVOIDED");
    }

    @Test
    @DisplayName("a typed cost per km is labelled an assumption")
    void settingIsAssumption() {
        CostPerKmView typed = new CostPerKmView(new BigDecimal("3"), "PEN", CostPerKmSource.SETTING, 0);
        ValueMetric money = metric(AiValueCalculator.compute(FROM, TO, AiValueAssumptions.defaults(), typed,
                allFacts(), NOW), "OPTIMIZATION_SAVINGS");
        assertThat(money.money()).isEqualByComparingTo("150.00");
        assertThat(money.assumption()).isTrue();
        assertThat(money.inputs()).containsEntry("costPerKmSource", "SETTING");
    }

    @Nested
    @DisplayName("assumptions")
    class Assumptions {

        @Test
        @DisplayName("defaults fill every missing field")
        void defaults() {
            AiValueAssumptions defaults = AiValueAssumptions.defaults();
            assertThat(defaults.currency()).isEqualTo("PEN");
            assertThat(defaults.planningMinutesPerOptimizedTrip()).isEqualTo(10);
            assertThat(defaults.minutesPerDocumentRead()).isEqualTo(5);
            assertThat(defaults.minutesPerOrderIntake()).isEqualTo(4);
            assertThat(defaults.aiCostCurrency()).isEqualTo("USD");
            assertThat(defaults.costPerKm()).isNull();
        }

        @Test
        @DisplayName("refuses negative money, absurd minutes, a factor over 50 and a malformed currency")
        void validation() {
            assertThatExceptionOfType(InvalidRequestException.class).isThrownBy(() -> new AiValueAssumptions(
                    new BigDecimal("-1"), null, null, null, null, null, null, null, null).validated());
            assertThatExceptionOfType(InvalidRequestException.class).isThrownBy(() -> new AiValueAssumptions(
                    null, null, 600, null, null, null, null, null, null).validated());
            assertThatExceptionOfType(InvalidRequestException.class).isThrownBy(() -> new AiValueAssumptions(
                    null, null, null, null, null, null, new BigDecimal("51"), null, null).validated());
            assertThatExceptionOfType(InvalidRequestException.class).isThrownBy(() -> new AiValueAssumptions(
                    null, "soles", null, null, null, null, null, null, null));
            assertThat(new AiValueAssumptions(null, "usd", null, null, null, null, null, null, null).currency())
                    .isEqualTo("USD");
        }
    }

    @Test
    @DisplayName("token cost: 250 000 tokens at 12.00 per million = 3.0000")
    void tokenCost() {
        assertThat(AiHubService.cost(250_000, new BigDecimal("12.00"))).isEqualByComparingTo("3.0000");
        assertThat(AiHubService.cost(250_000, null)).isNull();
    }
}
