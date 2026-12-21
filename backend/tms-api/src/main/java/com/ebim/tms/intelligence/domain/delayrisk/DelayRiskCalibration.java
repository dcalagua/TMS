package com.ebim.tms.intelligence.domain.delayrisk;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Predicted against actual (ADR-036 section 6): per band and per tenth of probability, how many
 * stops, the mean predicted probability and the share that actually arrived late - plus the Brier
 * score and the base rate's, so "the model is better than guessing the average" is a number and not
 * a claim. Pure.
 */
public final class DelayRiskCalibration {

    private DelayRiskCalibration() {
    }

    /** One scored stop: what was predicted and what happened. */
    public record Scored(double probability, boolean late) {
    }

    /**
     * @param stops         stops in the group
     * @param meanPredicted mean predicted probability, or null when empty
     * @param actualRate    share that arrived late, or null when empty
     */
    @DeclaredNullability
    public record Bucket(String label, double from, double to, int stops, @Nullable Double meanPredicted,
            @Nullable Double actualRate) {
    }

    /**
     * @param brierScore      mean squared error of the predictions (0 is perfect; lower is better)
     * @param baseRateBrier   the Brier score of always predicting the period's own late share - the
     *                        bar a model has to clear to be worth anything
     */
    @DeclaredNullability
    public record Summary(int stops, int late, @Nullable Double brierScore, @Nullable Double baseRateBrier,
            List<Bucket> bands,
            List<Bucket> bins) {

        public Summary {
            bands = List.copyOf(bands);
            bins = List.copyOf(bins);
        }
    }

    public static Summary of(List<Scored> scored, double mediumFrom, double highFrom) {
        int late = (int) scored.stream().filter(Scored::late).count();
        Double brier = null;
        Double baseBrier = null;
        if (!scored.isEmpty()) {
            double rate = (double) late / scored.size();
            double sum = 0;
            double baseSum = 0;
            for (Scored stop : scored) {
                double outcome = stop.late() ? 1 : 0;
                sum += Math.pow(stop.probability() - outcome, 2);
                baseSum += Math.pow(rate - outcome, 2);
            }
            brier = round(sum / scored.size());
            baseBrier = round(baseSum / scored.size());
        }
        List<Bucket> bands = List.of(
                bucket(RiskBand.LOW.name(), 0, mediumFrom, scored),
                bucket(RiskBand.MEDIUM.name(), mediumFrom, highFrom, scored),
                bucket(RiskBand.HIGH.name(), highFrom, 1.0000001, scored));
        List<Bucket> bins = new ArrayList<>(10);
        for (int i = 0; i < 10; i++) {
            double from = i / 10.0;
            double to = i == 9 ? 1.0000001 : (i + 1) / 10.0;
            bins.add(bucket((i * 10) + "-" + ((i + 1) * 10) + "%", from, to, scored));
        }
        return new Summary(scored.size(), late, brier, baseBrier, bands, bins);
    }

    private static Bucket bucket(String label, double from, double to, List<Scored> scored) {
        int count = 0;
        int late = 0;
        double predicted = 0;
        for (Scored stop : scored) {
            if (stop.probability() >= from && stop.probability() < to) {
                count++;
                predicted += stop.probability();
                if (stop.late()) {
                    late++;
                }
            }
        }
        return new Bucket(label, round(from), round(Math.min(1, to)), count,
                count == 0 ? null : round(predicted / count), count == 0 ? null : round((double) late / count));
    }

    private static double round(double value) {
        return Math.round(value * 1000) / 1000.0;
    }
}
