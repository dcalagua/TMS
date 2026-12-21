package com.ebim.tms.intelligence.application.delayrisk;

import com.ebim.tms.intelligence.domain.delayrisk.DelayRiskFeature;
import com.ebim.tms.intelligence.domain.delayrisk.DelayRiskModel;
import com.ebim.tms.intelligence.domain.delayrisk.RiskBand;
import com.ebim.tms.intelligence.domain.delayrisk.RiskProvenance;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Scores one stop (ADR-036). Pure and cheap - a handful of map lookups - so it runs on every read.
 *
 * <p>With a usable model ({@link #usable}) the probability is the model's score and the factors are
 * the feature values that pushed it up the most, each with the lateness rate observed for it and
 * how many stops that rate rests on. Without one it is {@link RiskProvenance#RULE}: the stamped ETA
 * against the window, pushed by the running delay, plus open incidents - the same reading the
 * control tower's {@code STOP_ETA_MISSES_WINDOW} makes, graded instead of yes/no.
 */
public final class DelayRiskPredictor {

    /** A factor must move the log-odds by at least this much to be worth naming. */
    static final double MIN_FACTOR_WEIGHT = 0.05;
    /** Pseudo-observations of the company-wide mean when a carrier's minutes-late are averaged. */
    static final double MINUTES_PRIOR = 5;

    private DelayRiskPredictor() {
    }

    /**
     * @param minSamples       served stops a model needs before it is trusted over the rule
     * @param factorMinSupport stops a value needs before it is named as a factor
     * @param mediumFrom       probability from which a stop is MEDIUM
     * @param highFrom         probability from which a stop is HIGH
     * @param maxFactors       factors returned per stop
     */
    public record Settings(int minSamples, int factorMinSupport, double mediumFrom, double highFrom, int maxFactors) {

        public static Settings defaults() {
            return new Settings(30, 5, 0.30, 0.60, 3);
        }
    }

    /**
     * Why a stop scores as it does.
     *
     * @param value      the value key (a carrier id, {@code PROJECTED_LATE}, ...)
     * @param label      what a person calls the value (carrier name, zone name), or null
     * @param lateRate   share of the stops with this value that arrived late (HISTORY only)
     * @param sampleSize stops with this value (HISTORY only)
     * @param weight     its push on the log-odds (0 under RULE)
     * @param minutes    slack or running delay in minutes, for those two factors
     * @param ratio      actual / planned leg time, for LEG_SLOWNESS
     * @param secondaryLabel the carrier's name on a CARRIER_ZONE factor
     */
    @DeclaredNullability
    public record Factor(DelayRiskFeature code, @Nullable String value, @Nullable String label,
            @Nullable String secondaryLabel, @Nullable Double lateRate, @Nullable Integer sampleSize, double weight,
            @Nullable Long minutes, @Nullable Double ratio) {
    }

    /** The answer for one stop. {@code sampleSize} is the model's (0 under RULE without a model). */
    public record Prediction(double probability, RiskBand band, long expectedDelayMinutes, RiskProvenance provenance,
            int sampleSize, List<Factor> factors) {

        public Prediction {
            factors = List.copyOf(factors);
        }
    }

    public static boolean usable(DelayRiskModel model, Settings settings) {
        return model != null && model.version() == DelayRiskModel.CURRENT_VERSION
                && model.sampleSize() >= settings.minSamples();
    }

    /**
     * @param projectedLateMinutes how far past the window the projection lands (0 when inside)
     * @param carrierKey           for the carrier's typical minutes late
     */
    public static Prediction predict(DelayRiskModel model, StopFeatures features, long projectedLateMinutes,
            String carrierKey, Settings settings) {
        if (!usable(model, settings)) {
            return rule(features, projectedLateMinutes, model == null ? 0 : model.sampleSize(), settings);
        }
        double p0 = model.baseRate();
        double base = DelayRiskFitter.logit(p0);
        double z = base + model.offset();
        List<Factor> candidates = new ArrayList<>();
        for (Map.Entry<DelayRiskFeature, String> entry : features.values().entrySet()) {
            DelayRiskModel.Cell cell = model.cell(entry.getKey(), entry.getValue());
            if (cell == null) {
                continue;
            }
            double rate = (cell.late() + model.priorStrength() * p0) / (cell.n() + model.priorStrength());
            double weight = model.lambda() * (DelayRiskFitter.logit(rate) - base);
            z += weight;
            if (weight >= MIN_FACTOR_WEIGHT && cell.n() >= settings.factorMinSupport()) {
                candidates.add(factor(entry.getKey(), entry.getValue(), features, cell.rate(), cell.n(), weight));
            }
        }
        double probability = round(DelayRiskFitter.sigmoid(z));
        candidates.sort(Comparator.comparingDouble(Factor::weight).reversed());
        List<Factor> factors = candidates.stream().limit(settings.maxFactors()).toList();
        long expected = Math.round(probability * Math.max(projectedLateMinutes, typicalMinutesLate(model, carrierKey)));
        return new Prediction(probability, RiskBand.of(probability, settings.mediumFrom(), settings.highFrom()),
                expected, RiskProvenance.HISTORY, model.sampleSize(), factors);
    }

    /** Probability only, for a backtest that scores served stops by the thousand. */
    public static double probability(DelayRiskModel model, StopFeatures features, Settings settings) {
        return predict(model, features, 0, null, settings).probability();
    }

    /**
     * The deterministic fallback. Graded on the projected slack because a binary "misses the
     * window" cannot rank a 2-minute miss below a 2-hour one.
     */
    static Prediction rule(StopFeatures features, long projectedLateMinutes, int sampleSize, Settings settings) {
        Long slack = features.slackMinutes();
        double probability;
        if (slack == null) {
            probability = 0.20;
        } else if (slack < 0) {
            probability = 0.85;
        } else if (slack < StopFeatures.SLACK_TIGHT) {
            probability = 0.55;
        } else if (slack < StopFeatures.SLACK_MODERATE) {
            probability = 0.25;
        } else {
            probability = 0.08;
        }
        if (features.incidents() > 0) {
            probability = Math.min(0.95, probability + 0.15);
        }
        List<Factor> factors = new ArrayList<>();
        if (slack != null && slack < StopFeatures.SLACK_TIGHT) {
            factors.add(factor(DelayRiskFeature.PLAN_SLACK, features.values().get(DelayRiskFeature.PLAN_SLACK),
                    features, null, null, 0));
        }
        Long delay = features.runningDelayMinutes();
        if (delay != null && delay > StopFeatures.DELAY_ON_TIME) {
            factors.add(factor(DelayRiskFeature.RUNNING_DELAY,
                    features.values().get(DelayRiskFeature.RUNNING_DELAY), features, null, null, 0));
        }
        if (features.incidents() > 0) {
            factors.add(factor(DelayRiskFeature.OPEN_INCIDENTS, "SOME", features, null, null, 0));
        }
        probability = round(probability);
        return new Prediction(probability, RiskBand.of(probability, settings.mediumFrom(), settings.highFrom()),
                Math.max(0, projectedLateMinutes), RiskProvenance.RULE, sampleSize,
                factors.stream().limit(settings.maxFactors()).toList());
    }

    /**
     * The minutes past the window a late stop of this carrier typically lands, smoothed towards the
     * company's mean so a carrier late once does not define its own expectation.
     */
    static double typicalMinutesLate(DelayRiskModel model, String carrierKey) {
        double global = model.meanMinutesLate();
        DelayRiskModel.Lateness lateness = carrierKey == null ? null : model.carrierLateness().get(carrierKey);
        if (lateness == null || lateness.late() == 0) {
            return global;
        }
        return (lateness.minutes() + MINUTES_PRIOR * global) / (lateness.late() + MINUTES_PRIOR);
    }

    private static Factor factor(DelayRiskFeature code, String value, StopFeatures features, Double rate,
            Integer support, double weight) {
        Long minutes = switch (code) {
            case PLAN_SLACK -> features.slackMinutes();
            case RUNNING_DELAY -> features.runningDelayMinutes();
            default -> null;
        };
        Double ratio = code == DelayRiskFeature.LEG_SLOWNESS ? features.legRatio() : null;
        String secondary = code == DelayRiskFeature.CARRIER_ZONE ? features.labels().get(DelayRiskFeature.CARRIER)
                : null;
        return new Factor(code, value, features.labels().get(code), secondary, rate == null ? null : round(rate),
                support, Math.round(weight * 1000) / 1000.0, minutes, ratio);
    }

    private static double round(double value) {
        return Math.round(value * 1000) / 1000.0;
    }
}
