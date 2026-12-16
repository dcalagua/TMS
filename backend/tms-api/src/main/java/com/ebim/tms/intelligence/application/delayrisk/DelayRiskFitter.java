package com.ebim.tms.intelligence.application.delayrisk;

import com.ebim.tms.intelligence.domain.delayrisk.DelayRiskFeature;
import com.ebim.tms.intelligence.domain.delayrisk.DelayRiskModel;
import com.ebim.tms.planning.application.StopPunctualityService.PunctualityStop;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Fits a {@link DelayRiskModel} from a company's served stops (ADR-036). Pure: no I/O, no clock -
 * the same history always gives the same model.
 *
 * <ol>
 *   <li>per destination, the median actual/planned leg ratio and the median service time;</li>
 *   <li>per served stop, its {@link StopFeatures} and whether it arrived after the window closed;</li>
 *   <li>per feature value, the stops and the late ones;</li>
 *   <li>{@code lambda} and {@code offset} by a bounded grid search on the leave-one-out
 *       log-likelihood - each stop scored with weights computed without it, so a value seen once
 *       cannot explain itself.</li>
 * </ol>
 * Cost: one pass per step over at most {@code maxObservations} stops; the grid is 31 x 31 sums over a
 * precomputed per-stop score.
 */
public final class DelayRiskFitter {

    static final double LAMBDA_MAX = 1.5;
    static final double LAMBDA_STEP = 0.05;
    static final double OFFSET_MAX = 1.5;
    static final double OFFSET_STEP = 0.1;
    /** Leg ratios beyond these are data errors (a leg recorded hours after the fact), not traffic. */
    static final double RATIO_FLOOR = 0.2;
    static final double RATIO_CEILING = 5.0;

    private DelayRiskFitter() {
    }

    /** A served stop as the fit sees it. */
    record Observation(StopFeatures features, boolean late, long minutesLate, String carrier) {
    }

    public static DelayRiskModel fit(List<PunctualityStop> served, double priorStrength, OffsetDateTime fittedAt,
            LocalDate windowFrom, LocalDate windowTo) {
        Map<String, DelayRiskModel.SegmentStats> destinations = destinationStats(served);
        List<Observation> observations = observations(served, destinations);

        Map<String, Map<String, int[]>> counts = new HashMap<>();
        Map<String, double[]> carrierLateness = new HashMap<>();
        int late = 0;
        double lateMinutes = 0;
        for (Observation observation : observations) {
            if (observation.late()) {
                late++;
                lateMinutes += observation.minutesLate();
                if (observation.carrier() != null) {
                    double[] sums = carrierLateness.computeIfAbsent(observation.carrier(), key -> new double[2]);
                    sums[0]++;
                    sums[1] += observation.minutesLate();
                }
            }
            for (Map.Entry<DelayRiskFeature, String> value : observation.features().values().entrySet()) {
                int[] cell = counts.computeIfAbsent(value.getKey().name(), key -> new HashMap<>())
                        .computeIfAbsent(value.getValue(), key -> new int[2]);
                cell[0]++;
                if (observation.late()) {
                    cell[1]++;
                }
            }
        }
        int n = observations.size();
        Map<String, Map<String, DelayRiskModel.Cell>> cells = new HashMap<>();
        counts.forEach((feature, byValue) -> {
            Map<String, DelayRiskModel.Cell> converted = new HashMap<>();
            byValue.forEach((value, cell) -> converted.put(value, new DelayRiskModel.Cell(cell[0], cell[1])));
            cells.put(feature, converted);
        });
        Map<String, DelayRiskModel.Lateness> lateness = new HashMap<>();
        carrierLateness.forEach((carrier, sums) ->
                lateness.put(carrier, new DelayRiskModel.Lateness((int) sums[0], sums[1])));

        DelayRiskModel unscaled = new DelayRiskModel(DelayRiskModel.CURRENT_VERSION, fittedAt, windowFrom, windowTo,
                n, late, priorStrength, 1.0, 0.0, late == 0 ? 0 : lateMinutes / late, cells, destinations,
                lateness);
        double[] scale = scale(unscaled, observations);
        return new DelayRiskModel(DelayRiskModel.CURRENT_VERSION, fittedAt, windowFrom, windowTo, n, late,
                priorStrength, scale[0], scale[1], unscaled.meanMinutesLate(), cells, destinations, lateness);
    }

    static List<Observation> observations(List<PunctualityStop> served,
            Map<String, DelayRiskModel.SegmentStats> destinations) {
        List<Observation> observations = new ArrayList<>(served.size());
        for (PunctualityStop stop : served) {
            if (stop.actualArrivalAt() == null || stop.windowEndAt() == null) {
                continue;
            }
            DelayRiskModel.SegmentStats destination = stop.destinationId() == null ? null
                    : destinations.get(stop.destinationId().toString());
            long minutesPast = Duration.between(stop.windowEndAt(), stop.actualArrivalAt()).toMinutes();
            boolean late = stop.actualArrivalAt().isAfter(stop.windowEndAt());
            observations.add(new Observation(StopFeatures.ofServed(stop, destination), late,
                    late ? Math.max(0, minutesPast) : 0, stop.carrierKey()));
        }
        return observations;
    }

    /** Median leg ratio and service time per destination, from the stops that recorded both ends. */
    static Map<String, DelayRiskModel.SegmentStats> destinationStats(List<PunctualityStop> served) {
        Map<String, List<Double>> ratios = new HashMap<>();
        Map<String, List<Double>> services = new HashMap<>();
        for (PunctualityStop stop : served) {
            if (stop.destinationId() == null) {
                continue;
            }
            String key = stop.destinationId().toString();
            Double planned = minutes(stop.previousPlannedDepartureAt(), stop.etaArrivalAt());
            Double actual = minutes(stop.previousActualDepartureAt(), stop.actualArrivalAt());
            if (planned != null && actual != null && planned >= 1 && actual >= 0) {
                double ratio = Math.min(RATIO_CEILING, Math.max(RATIO_FLOOR, actual / planned));
                ratios.computeIfAbsent(key, k -> new ArrayList<>()).add(ratio);
            }
            Double service = minutes(stop.actualArrivalAt(), stop.actualDepartureAt());
            if (service != null && service >= 0) {
                services.computeIfAbsent(key, k -> new ArrayList<>()).add(service);
            }
        }
        Map<String, DelayRiskModel.SegmentStats> stats = new HashMap<>();
        java.util.Set<String> keys = new java.util.HashSet<>(ratios.keySet());
        keys.addAll(services.keySet());
        for (String key : keys) {
            List<Double> legRatios = ratios.getOrDefault(key, List.of());
            List<Double> serviceMinutes = services.getOrDefault(key, List.of());
            stats.put(key, new DelayRiskModel.SegmentStats(legRatios.size(), median(legRatios, 1.0),
                    serviceMinutes.size(), median(serviceMinutes, 0.0)));
        }
        return stats;
    }

    /**
     * The (lambda, offset) pair with the best leave-one-out log-likelihood, or (1, 0) without data.
     * Each stop's score is the sum of the weights of its values with that stop taken out of the
     * counts.
     */
    static double[] scale(DelayRiskModel model, List<Observation> observations) {
        if (observations.isEmpty() || model.lateCount() == 0 || model.lateCount() == model.sampleSize()) {
            return new double[] {observations.isEmpty() ? 1.0 : 0.0, 0.0};
        }
        double p0 = model.baseRate();
        double base = logit(p0);
        double k = model.priorStrength();
        double[] scores = new double[observations.size()];
        boolean[] outcomes = new boolean[observations.size()];
        for (int i = 0; i < observations.size(); i++) {
            Observation observation = observations.get(i);
            int y = observation.late() ? 1 : 0;
            double sum = 0;
            for (Map.Entry<DelayRiskFeature, String> value : observation.features().values().entrySet()) {
                DelayRiskModel.Cell cell = model.cell(value.getKey(), value.getValue());
                if (cell == null) {
                    continue;
                }
                double rate = (cell.late() - y + k * p0) / (cell.n() - 1 + k);
                sum += logit(rate) - base;
            }
            scores[i] = sum;
            outcomes[i] = observation.late();
        }
        double bestLambda = 0;
        double bestOffset = 0;
        double best = Double.NEGATIVE_INFINITY;
        for (int a = 0; a * LAMBDA_STEP <= LAMBDA_MAX + 1e-9; a++) {
            double lambda = a * LAMBDA_STEP;
            for (int b = 0; -OFFSET_MAX + b * OFFSET_STEP <= OFFSET_MAX + 1e-9; b++) {
                double offset = -OFFSET_MAX + b * OFFSET_STEP;
                double likelihood = 0;
                for (int i = 0; i < scores.length; i++) {
                    double p = clamp(sigmoid(base + offset + lambda * scores[i]));
                    likelihood += outcomes[i] ? Math.log(p) : Math.log(1 - p);
                }
                if (likelihood > best + 1e-12) {
                    best = likelihood;
                    bestLambda = lambda;
                    bestOffset = offset;
                }
            }
        }
        return new double[] {round(bestLambda), round(bestOffset)};
    }

    static double logit(double p) {
        double q = clamp(p);
        return Math.log(q / (1 - q));
    }

    static double sigmoid(double z) {
        return 1 / (1 + Math.exp(-z));
    }

    static double clamp(double p) {
        return Math.min(1 - 1e-6, Math.max(1e-6, p));
    }

    private static double round(double value) {
        return Math.round(value * 1000) / 1000.0;
    }

    private static Double minutes(OffsetDateTime from, OffsetDateTime to) {
        return from == null || to == null ? null : Duration.between(from, to).toSeconds() / 60.0;
    }

    static double median(List<Double> values, double empty) {
        if (values.isEmpty()) {
            return empty;
        }
        List<Double> sorted = new ArrayList<>(values);
        sorted.sort(Double::compare);
        int middle = sorted.size() / 2;
        double value = sorted.size() % 2 == 1 ? sorted.get(middle) : (sorted.get(middle - 1) + sorted.get(middle)) / 2;
        return Math.round(value * 1000) / 1000.0;
    }
}
