package com.ebim.tms.intelligence.evals;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What one run of one dataset produced, and whether it clears the feature's gate. */
public final class EvalResults {

    private EvalResults() {
    }

    public enum Status {
        /** Every check passed. */
        PASS,
        /** At least one check failed: a model (or product) failure, graded. */
        FAIL,
        /** The harness could not grade it (exception, script mismatch, API error): never counted as a model failure. */
        ERROR
    }

    /** A judge's verdict on one piece of prose (live mode, optional, never gating). */
    public record JudgeVerdict(String rubric, boolean passed, String reasons) {
    }

    public record CaseResult(String caseId, String title, List<String> tags, boolean critical, int rep, Status status,
            String aiStatus, List<Check> checks, Map<String, Object> actual, int calls, long inputTokens,
            long outputTokens, boolean tokensEstimated, long latencyMs, String error, List<JudgeVerdict> judge) {

        public CaseResult {
            tags = List.copyOf(tags);
            checks = List.copyOf(checks);
            judge = List.copyOf(judge);
        }

        public List<Check> failedChecks() {
            return checks.stream().filter(check -> !check.passed()).toList();
        }
    }

    /** Pass rate of one check name across the dataset. */
    public record CheckStat(String name, int passed, int total) {
    }

    public record FeatureResult(EvalDataset dataset, EvalMode mode, String model, int reps, List<CaseResult> results,
            int skipped) {

        public FeatureResult {
            results = List.copyOf(results);
        }

        public long graded() {
            return results.stream().filter(result -> result.status() != Status.ERROR).count();
        }

        public long passed() {
            return results.stream().filter(result -> result.status() == Status.PASS).count();
        }

        public long errors() {
            return results.stream().filter(result -> result.status() == Status.ERROR).count();
        }

        /** Passed over graded (errors excluded - they are reported apart, and block the gate on their own). */
        public double passRate() {
            long graded = graded();
            return graded == 0 ? 0 : (double) passed() / graded;
        }

        public List<CaseResult> criticalFailures() {
            return results.stream().filter(result -> result.critical() && result.status() != Status.PASS).toList();
        }

        /**
         * The gate: pass rate at or above the dataset's threshold, every critical case passing, and no
         * harness error (mock) / at most 5 % of attempts erroring (live, where a 529 is not the model's fault).
         */
        public boolean gatePassed() {
            double errorShare = results.isEmpty() ? 0 : (double) errors() / results.size();
            boolean errorsOk = mode == EvalMode.MOCK ? errors() == 0 : errorShare <= 0.05;
            return !results.isEmpty() && passRate() + 1e-9 >= dataset.passThreshold() && criticalFailures().isEmpty()
                    && errorsOk;
        }

        public List<CheckStat> checkStats() {
            Map<String, int[]> stats = new LinkedHashMap<>();
            for (CaseResult result : results) {
                for (Check check : result.checks()) {
                    String key = check.name().contains(":") ? check.name().substring(0, check.name().indexOf(':'))
                            : check.name();
                    int[] counts = stats.computeIfAbsent(key, ignored -> new int[2]);
                    counts[1]++;
                    if (check.passed()) {
                        counts[0]++;
                    }
                }
            }
            List<CheckStat> out = new ArrayList<>();
            stats.forEach((name, counts) -> out.add(new CheckStat(name, counts[0], counts[1])));
            return out;
        }

        public long inputTokens() {
            return results.stream().mapToLong(CaseResult::inputTokens).sum();
        }

        public long outputTokens() {
            return results.stream().mapToLong(CaseResult::outputTokens).sum();
        }

        public long percentileLatency(double percentile) {
            List<Long> latencies = results.stream().filter(result -> result.status() != Status.ERROR)
                    .map(CaseResult::latencyMs).sorted().toList();
            if (latencies.isEmpty()) {
                return 0;
            }
            int index = (int) Math.ceil(percentile * latencies.size()) - 1;
            return latencies.get(Math.max(0, Math.min(index, latencies.size() - 1)));
        }
    }
}
