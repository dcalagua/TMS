package com.ebim.tms.intelligence.application.hub;

import com.ebim.tms.intelligence.application.hub.AiValueViews.Bucketing;
import com.ebim.tms.intelligence.application.hub.AiValueViews.CostPerKmSource;
import com.ebim.tms.intelligence.application.hub.AiValueViews.CostPerKmView;
import com.ebim.tms.intelligence.application.hub.AiValueViews.OmittedMetric;
import com.ebim.tms.intelligence.application.hub.AiValueViews.TrendPoint;
import com.ebim.tms.intelligence.application.hub.AiValueViews.ValueMetric;
import com.ebim.tms.intelligence.application.hub.AiValueViews.ValueReportView;
import com.ebim.tms.intelligence.application.hub.AiValueViews.ValueUnit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The formulas of «Valor generado» (ADR-035 addendum "AI hub"), pure: facts in, report out, no I/O.
 * Every formula is stated next to the metric it produces and returned as {@code inputs}, so the screen
 * prints exactly what was multiplied by what.
 *
 * <ul>
 *   <li><b>KM_SAVED</b> = Σ max(0, km before − km after) over the trips whose stop order an optimiser
 *       proposal set (V78, {@code sequence_source = OPTIMIZED}), cancelled trips excluded.</li>
 *   <li><b>OPTIMIZATION_SAVINGS</b> = KM_SAVED × cost per km (the company's setting, else the average of
 *       fuel + maintenance + depreciation per km over its active own-fleet cost profiles in the report
 *       currency).</li>
 *   <li><b>CO2_AVOIDED</b> = Σ km saved × the vehicle type's kg CO2e/km (V73); trips whose type has no
 *       factor use the company's fallback factor (an assumption) or are left out and counted.</li>
 *   <li><b>PLANNING_HOURS_SAVED</b> = optimised trips × minutes per optimised trip ÷ 60 (an assumption);
 *       priced × hourly labour cost when one is set.</li>
 *   <li><b>INVOICE_RECOVERED</b> = Σ positive whole-invoice differences (billed over expected, outside
 *       tolerance) refused - the difference rejected or the invoice rejected - by invoice date (the
 *       settlement KPI's "saved", V64). Per currency; only the report currency is added to the total.</li>
 *   <li><b>DOCUMENTS_READ</b>, <b>ORDER_INTAKES</b> = successful AI calls of IA-2 / IA-4 ({@code tms.ai_usage},
 *       outcome OK) × minutes each ÷ 60 (assumptions); priced × hourly labour cost when set.</li>
 *   <li><b>CUSTOMER_SATISFACTION</b> = the average delivery rating (1-5) of the range (V80), with the
 *       first and last bucket's average as the trend.</li>
 * </ul>
 *
 * <p>Late deliveries avoided are deliberately <b>omitted</b>: nobody observes the delay that did not
 * happen, and the delay model (ADR-036) predicts; it does not record what a person did about it.
 */
public final class AiValueCalculator {

    static final long WEEKLY_UP_TO_DAYS = 92;
    private static final BigDecimal SIXTY = BigDecimal.valueOf(60);

    private AiValueCalculator() {
    }

    /** One planning day of optimised trips, with the emission factor of their vehicle type (or null). */
    public record OptimizationDay(LocalDate day, long trips, BigDecimal baselineKm, BigDecimal resultKm,
            BigDecimal savedKm, BigDecimal emissionFactorKgPerKm) {
    }

    /** One bucket of the settlement KPI in one currency. */
    public record RecoveryBucket(LocalDate start, String currency, BigDecimal observed, BigDecimal recovered,
            long invoicesWithDiscrepancy) {
    }

    /** One day of successful AI readings. */
    public record AiReadDay(LocalDate day, long documentsRead, long orderIntakes) {
    }

    /** One bucket's delivery ratings. */
    public record SatisfactionBucket(LocalDate start, long count, BigDecimal averageRating) {
    }

    /** The whole range's delivery ratings. */
    public record SatisfactionTotal(long count, BigDecimal averageRating, Integer score) {
    }

    /**
     * Everything the formulas read. A {@code null} list means the caller may not read that family: its
     * metrics come back unavailable with {@code NO_PERMISSION}, never as a zero.
     */
    public record Facts(
            List<OptimizationDay> optimization,
            List<RecoveryBucket> recovery,
            List<AiReadDay> aiReads,
            List<SatisfactionBucket> satisfaction,
            SatisfactionTotal satisfactionTotal) {
    }

    public static Bucketing bucketing(LocalDate from, LocalDate to) {
        return ChronoUnit.DAYS.between(from, to) + 1 <= WEEKLY_UP_TO_DAYS ? Bucketing.WEEK : Bucketing.MONTH;
    }

    /** The buckets of the range, each clipped to it: ISO weeks (Monday first) or calendar months. */
    public static List<LocalDate[]> buckets(LocalDate from, LocalDate to, Bucketing bucketing) {
        List<LocalDate[]> buckets = new ArrayList<>();
        LocalDate start = from;
        while (!start.isAfter(to)) {
            LocalDate end = bucketing == Bucketing.WEEK
                    ? start.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
                    : start.with(TemporalAdjusters.lastDayOfMonth());
            if (end.isAfter(to)) {
                end = to;
            }
            buckets.add(new LocalDate[] {start, end});
            start = end.plusDays(1);
        }
        return buckets;
    }

    public static ValueReportView compute(LocalDate from, LocalDate to, AiValueAssumptions assumptions,
            CostPerKmView costPerKm, Facts facts, OffsetDateTime generatedAt) {
        String currency = assumptions.currency();
        Bucketing bucketing = bucketing(from, to);
        List<LocalDate[]> buckets = buckets(from, to, bucketing);
        BigDecimal labor = assumptions.hourlyLaborCost();
        List<ValueMetric> metrics = new ArrayList<>();
        BigDecimal totalMoney = BigDecimal.ZERO;
        BigDecimal totalHours = BigDecimal.ZERO;

        // --- route optimisation: km, money, CO2, planning hours --------------------------------
        List<OptimizationDay> optimization = facts.optimization();
        if (optimization == null) {
            for (String code : List.of("KM_SAVED", "OPTIMIZATION_SAVINGS", "CO2_AVOIDED", "PLANNING_HOURS_SAVED")) {
                metrics.add(unavailable(code, "NO_PERMISSION", unitOf(code)));
            }
        } else {
            long trips = 0;
            BigDecimal baseline = BigDecimal.ZERO;
            BigDecimal result = BigDecimal.ZERO;
            BigDecimal saved = BigDecimal.ZERO;
            BigDecimal co2 = BigDecimal.ZERO;
            BigDecimal kmWithFactor = BigDecimal.ZERO;
            BigDecimal kmWithFallback = BigDecimal.ZERO;
            BigDecimal kmWithoutFactor = BigDecimal.ZERO;
            BigDecimal fallback = assumptions.fallbackEmissionFactorKgPerKm();
            for (OptimizationDay day : optimization) {
                trips += day.trips();
                baseline = baseline.add(nz(day.baselineKm()));
                result = result.add(nz(day.resultKm()));
                saved = saved.add(nz(day.savedKm()));
                BigDecimal dayCo2 = co2Of(day, fallback);
                if (day.emissionFactorKgPerKm() != null) {
                    kmWithFactor = kmWithFactor.add(nz(day.savedKm()));
                } else if (fallback != null) {
                    kmWithFallback = kmWithFallback.add(nz(day.savedKm()));
                } else {
                    kmWithoutFactor = kmWithoutFactor.add(nz(day.savedKm()));
                }
                if (dayCo2 != null) {
                    co2 = co2.add(dayCo2);
                }
            }
            Map<String, Object> kmInputs = new LinkedHashMap<>();
            kmInputs.put("trips", trips);
            kmInputs.put("baselineKm", km(baseline));
            kmInputs.put("resultKm", km(result));
            metrics.add(new ValueMetric("KM_SAVED", true, null, km(saved), ValueUnit.KM, null, null, false, kmInputs));

            Map<String, Object> moneyInputs = new LinkedHashMap<>();
            moneyInputs.put("kmSaved", km(saved));
            moneyInputs.put("costPerKm", costPerKm.value());
            moneyInputs.put("costPerKmSource", costPerKm.source().name());
            moneyInputs.put("profiles", costPerKm.profiles());
            if (costPerKm.value() == null) {
                metrics.add(new ValueMetric("OPTIMIZATION_SAVINGS", false, "NO_COST_PER_KM", null, ValueUnit.MONEY,
                        null, currency, false, moneyInputs));
            } else {
                BigDecimal money = money(saved.multiply(costPerKm.value()));
                totalMoney = totalMoney.add(money);
                metrics.add(new ValueMetric("OPTIMIZATION_SAVINGS", true, null, money, ValueUnit.MONEY, money, currency,
                        costPerKm.source() == CostPerKmSource.SETTING, moneyInputs));
            }

            Map<String, Object> co2Inputs = new LinkedHashMap<>();
            co2Inputs.put("kmWithFactor", km(kmWithFactor));
            co2Inputs.put("kmWithFallback", km(kmWithFallback));
            co2Inputs.put("kmWithoutFactor", km(kmWithoutFactor));
            co2Inputs.put("fallbackFactor", fallback);
            boolean co2Known = kmWithFactor.signum() > 0 || kmWithFallback.signum() > 0;
            if (!co2Known && saved.signum() > 0) {
                metrics.add(new ValueMetric("CO2_AVOIDED", false, "NO_EMISSION_FACTOR", null, ValueUnit.KG_CO2E, null,
                        null, false, co2Inputs));
            } else {
                metrics.add(new ValueMetric("CO2_AVOIDED", true, null, kg(co2), ValueUnit.KG_CO2E, null, null,
                        kmWithFallback.signum() > 0, co2Inputs));
            }

            BigDecimal hours = hours(BigDecimal.valueOf(trips)
                    .multiply(BigDecimal.valueOf(assumptions.planningMinutesPerOptimizedTrip())));
            totalHours = totalHours.add(hours);
            BigDecimal planningMoney = labor == null ? null : money(hours.multiply(labor));
            if (planningMoney != null) {
                totalMoney = totalMoney.add(planningMoney);
            }
            Map<String, Object> planningInputs = new LinkedHashMap<>();
            planningInputs.put("trips", trips);
            planningInputs.put("minutesPerTrip", assumptions.planningMinutesPerOptimizedTrip());
            planningInputs.put("hourlyLaborCost", labor);
            metrics.add(new ValueMetric("PLANNING_HOURS_SAVED", true, null, hours, ValueUnit.HOURS, planningMoney,
                    planningMoney == null ? null : currency, true, planningInputs));
        }

        // --- freight audit: money recovered ----------------------------------------------------
        Map<String, BigDecimal> otherCurrencies = new TreeMap<>();
        if (facts.recovery() == null) {
            metrics.add(unavailable("INVOICE_RECOVERED", "NO_PERMISSION", ValueUnit.MONEY));
        } else {
            Map<String, BigDecimal> recoveredByCurrency = new TreeMap<>();
            Map<String, BigDecimal> observedByCurrency = new TreeMap<>();
            long withDiscrepancy = 0;
            for (RecoveryBucket bucket : facts.recovery()) {
                recoveredByCurrency.merge(bucket.currency(), nz(bucket.recovered()), BigDecimal::add);
                observedByCurrency.merge(bucket.currency(), nz(bucket.observed()), BigDecimal::add);
                withDiscrepancy += bucket.invoicesWithDiscrepancy();
            }
            BigDecimal recovered = money(recoveredByCurrency.getOrDefault(currency, BigDecimal.ZERO));
            totalMoney = totalMoney.add(recovered);
            recoveredByCurrency.forEach((code, amount) -> {
                if (!code.equals(currency) && amount.signum() != 0) {
                    otherCurrencies.put(code, money(amount));
                }
            });
            Map<String, Object> inputs = new LinkedHashMap<>();
            inputs.put("observed", money(observedByCurrency.getOrDefault(currency, BigDecimal.ZERO)));
            inputs.put("invoicesWithDiscrepancy", withDiscrepancy);
            inputs.put("otherCurrencies", new TreeMap<>(otherCurrencies));
            metrics.add(new ValueMetric("INVOICE_RECOVERED", true, null, recovered, ValueUnit.MONEY, recovered,
                    currency, false, inputs));
        }

        // --- AI readings: documents and orders ---------------------------------------------------
        long documents = 0;
        long intakes = 0;
        for (AiReadDay day : facts.aiReads() == null ? List.<AiReadDay>of() : facts.aiReads()) {
            documents += day.documentsRead();
            intakes += day.orderIntakes();
        }
        for (Object[] reading : List.of(
                new Object[] {"DOCUMENTS_READ", documents, assumptions.minutesPerDocumentRead()},
                new Object[] {"ORDER_INTAKES", intakes, assumptions.minutesPerOrderIntake()})) {
            long count = (Long) reading[1];
            int minutes = (Integer) reading[2];
            BigDecimal hours = hours(BigDecimal.valueOf(count).multiply(BigDecimal.valueOf(minutes)));
            totalHours = totalHours.add(hours);
            BigDecimal value = labor == null ? null : money(hours.multiply(labor));
            if (value != null) {
                totalMoney = totalMoney.add(value);
            }
            Map<String, Object> inputs = new LinkedHashMap<>();
            inputs.put("count", count);
            inputs.put("minutesEach", minutes);
            inputs.put("hours", hours);
            inputs.put("hourlyLaborCost", labor);
            metrics.add(new ValueMetric((String) reading[0], true, null, BigDecimal.valueOf(count), ValueUnit.COUNT,
                    value, value == null ? null : currency, true, inputs));
        }

        // --- customer satisfaction ----------------------------------------------------------------
        if (facts.satisfaction() == null || facts.satisfactionTotal() == null) {
            metrics.add(unavailable("CUSTOMER_SATISFACTION", "NO_PERMISSION", ValueUnit.RATING));
        } else if (facts.satisfactionTotal().count() == 0) {
            metrics.add(unavailable("CUSTOMER_SATISFACTION", "NO_SURVEYS", ValueUnit.RATING));
        } else {
            List<SatisfactionBucket> rated = facts.satisfaction().stream()
                    .filter(bucket -> bucket.count() > 0 && bucket.averageRating() != null).toList();
            Map<String, Object> inputs = new LinkedHashMap<>();
            inputs.put("surveys", facts.satisfactionTotal().count());
            inputs.put("score", facts.satisfactionTotal().score());
            inputs.put("firstAverage", rated.isEmpty() ? null : rated.get(0).averageRating());
            inputs.put("lastAverage", rated.isEmpty() ? null : rated.get(rated.size() - 1).averageRating());
            metrics.add(new ValueMetric("CUSTOMER_SATISFACTION", true, null, facts.satisfactionTotal().averageRating(),
                    ValueUnit.RATING, null, null, false, inputs));
        }

        List<TrendPoint> trend = trend(buckets, assumptions, costPerKm, facts);
        List<OmittedMetric> omitted = List.of(new OmittedMetric("LATE_DELIVERIES_AVOIDED", "NOT_OBSERVABLE"));
        return new ValueReportView(from, to, currency, bucketing, generatedAt,
                AiValueAssumptionsView.from(assumptions), costPerKm, metrics,
                money(totalMoney), totalHours.setScale(1, RoundingMode.HALF_UP), otherCurrencies, trend, omitted);
    }

    private static List<TrendPoint> trend(List<LocalDate[]> buckets, AiValueAssumptions assumptions,
            CostPerKmView costPerKm, Facts facts) {
        BigDecimal labor = assumptions.hourlyLaborCost();
        List<TrendPoint> points = new ArrayList<>();
        for (LocalDate[] bucket : buckets) {
            LocalDate start = bucket[0];
            LocalDate end = bucket[1];
            BigDecimal km = BigDecimal.ZERO;
            BigDecimal co2 = BigDecimal.ZERO;
            long trips = 0;
            if (facts.optimization() != null) {
                for (OptimizationDay day : facts.optimization()) {
                    if (within(day.day(), start, end)) {
                        km = km.add(nz(day.savedKm()));
                        trips += day.trips();
                        BigDecimal dayCo2 = co2Of(day, assumptions.fallbackEmissionFactorKgPerKm());
                        if (dayCo2 != null) {
                            co2 = co2.add(dayCo2);
                        }
                    }
                }
            }
            long documents = 0;
            long intakes = 0;
            for (AiReadDay day : facts.aiReads() == null ? List.<AiReadDay>of() : facts.aiReads()) {
                if (within(day.day(), start, end)) {
                    documents += day.documentsRead();
                    intakes += day.orderIntakes();
                }
            }
            BigDecimal minutes = BigDecimal.valueOf(trips * assumptions.planningMinutesPerOptimizedTrip()
                    + documents * assumptions.minutesPerDocumentRead() + intakes * assumptions.minutesPerOrderIntake());
            BigDecimal hours = hours(minutes);
            BigDecimal recovered = BigDecimal.ZERO;
            if (facts.recovery() != null) {
                for (RecoveryBucket recovery : facts.recovery()) {
                    if (recovery.start().equals(start) && assumptions.currency().equals(recovery.currency())) {
                        recovered = recovered.add(nz(recovery.recovered()));
                    }
                }
            }
            BigDecimal satisfaction = null;
            long surveys = 0;
            if (facts.satisfaction() != null) {
                for (SatisfactionBucket rating : facts.satisfaction()) {
                    if (rating.start().equals(start)) {
                        satisfaction = rating.averageRating();
                        surveys = rating.count();
                    }
                }
            }
            points.add(new TrendPoint(start, end, km(km),
                    costPerKm.value() == null || facts.optimization() == null ? null : money(km.multiply(costPerKm.value())),
                    facts.recovery() == null ? null : money(recovered),
                    labor == null ? null : money(hours.multiply(labor)), hours, kg(co2), satisfaction, surveys));
        }
        return points;
    }

    /** km saved × the type's factor, else × the fallback; null when neither exists. */
    private static BigDecimal co2Of(OptimizationDay day, BigDecimal fallback) {
        BigDecimal factor = day.emissionFactorKgPerKm() != null ? day.emissionFactorKgPerKm() : fallback;
        return factor == null ? null : nz(day.savedKm()).multiply(factor);
    }

    private static ValueMetric unavailable(String code, String reason, ValueUnit unit) {
        return new ValueMetric(code, false, reason, null, unit, null, null, false, Map.of());
    }

    private static ValueUnit unitOf(String code) {
        return switch (code) {
            case "KM_SAVED" -> ValueUnit.KM;
            case "CO2_AVOIDED" -> ValueUnit.KG_CO2E;
            case "PLANNING_HOURS_SAVED" -> ValueUnit.HOURS;
            default -> ValueUnit.MONEY;
        };
    }

    private static boolean within(LocalDate day, LocalDate start, LocalDate end) {
        return day != null && !day.isBefore(start) && !day.isAfter(end);
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    static BigDecimal km(BigDecimal value) {
        return value.setScale(1, RoundingMode.HALF_UP);
    }

    static BigDecimal kg(BigDecimal value) {
        return value.setScale(1, RoundingMode.HALF_UP);
    }

    /** Minutes to hours, one decimal. */
    static BigDecimal hours(BigDecimal minutes) {
        return minutes.divide(SIXTY, 1, RoundingMode.HALF_UP);
    }
}
