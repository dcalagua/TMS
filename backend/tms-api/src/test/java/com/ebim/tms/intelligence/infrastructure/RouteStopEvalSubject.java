package com.ebim.tms.intelligence.infrastructure;

import com.ebim.tms.intelligence.application.AiFeatures;
import com.ebim.tms.intelligence.application.AiOutcome;
import com.ebim.tms.intelligence.evals.Check;
import com.ebim.tms.intelligence.evals.EvalContext;
import com.ebim.tms.intelligence.evals.EvalDataset;
import com.ebim.tms.intelligence.evals.EvalMode;
import com.ebim.tms.intelligence.evals.EvalSubject;
import com.ebim.tms.intelligence.evals.Graders;
import com.ebim.tms.intelligence.evals.Json;
import com.ebim.tms.intelligence.evals.RecordingAiPort;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort.AdviceFailedException;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort.StopSequenceAdvice;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort.StopSequenceQuestion;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ADR-030's «Optimizar paradas» under eval: a route (origin, stops, distance matrix) through
 * {@link MeteredStopSequenceAdvisor#advise} - the port every caller receives, with ADR-035's gates and
 * metering - and the caller's own acceptance rule ({@code namesEveryStopOnce}). Graded on the
 * proposal's validity, on its length against the current order and against the optimum (Held-Karp,
 * exact for the sizes the master uses), and on the rationale (Spanish, "parada N" only for stops that
 * exist, no link).
 *
 * <p>Input: {@code origin} [lat, lng], {@code stops} [[lat, lng]...], optional {@code distanceKm}
 * (else great-circle x 1.25). Expected: {@code status} (GENERATED, or REJECTED for an answer the caller
 * refuses), {@code maxRatioToOptimal} (default 1.10).
 */
public class RouteStopEvalSubject implements EvalSubject {

    private static final Pattern STOP_MENTION = Pattern.compile("(?i)parada\\s+(\\d+)");

    @Override
    public String feature() {
        return "route-stops";
    }

    @Override
    public Outcome run(EvalDataset.EvalCase evalCase, EvalContext context) {
        Map<String, Object> input = evalCase.input();
        Map<String, Object> expected = evalCase.expected();
        GeoPoint origin = point(Json.list(input, "origin"));
        List<GeoPoint> stops = new ArrayList<>();
        for (Object raw : Json.list(input, "stops")) {
            stops.add(point((List<?>) raw));
        }
        List<List<BigDecimal>> matrix = Json.has(input, "distanceKm") ? matrix(Json.list(input, "distanceKm"))
                : matrix(origin, stops);
        StopSequenceQuestion question = new StopSequenceQuestion(origin, stops, matrix);

        StopSequenceAdvisorPort provider = context.mode() == EvalMode.LIVE
                ? recording(context.live().routeProvider(), context) : replay(context);
        MeteredStopSequenceAdvisor advisor = new MeteredStopSequenceAdvisor(context.assistant(), provider);
        CompanyScope scope = context.scope(Permission.MASTERDATA_ROUTE_MANAGE);

        String status;
        StopSequenceAdvice advice = null;
        try {
            advice = advisor.advise(scope, question);
            // RouteStopOptimizationService refuses a sequence that does not name every stop exactly once.
            status = StopSequenceAdvisorPort.namesEveryStopOnce(advice.sequence(), stops.size()) ? "GENERATED"
                    : "REJECTED";
        } catch (AdviceFailedException failed) {
            status = failed.reason().name();
        }

        List<Check> checks = new ArrayList<>();
        String wantStatus = Json.str(expected, "status", "GENERATED");
        checks.add(Check.of("status", wantStatus.equals(status), wantStatus, status));
        Map<String, Object> actual = new LinkedHashMap<>();
        double current = length(matrix, identity(stops.size()));
        double optimal = optimal(matrix, stops.size());
        actual.put("currentKm", round(current));
        actual.put("optimalKm", round(optimal));
        if (advice != null) {
            actual.put("sequence", advice.sequence());
            actual.put("rationale", advice.rationale());
        }
        if ("GENERATED".equals(status) && "GENERATED".equals(wantStatus)) {
            double proposed = length(matrix, advice.sequence());
            actual.put("proposedKm", round(proposed));
            checks.add(Check.of("not-worse-than-current", proposed <= current + 0.01, "<= " + round(current),
                    round(proposed)));
            double ratio = Json.dbl(expected, "maxRatioToOptimal") == null ? 1.10 : Json.dbl(expected, "maxRatioToOptimal");
            checks.add(Check.of("near-optimal", proposed <= optimal * ratio + 0.01, "<= " + ratio + " x " + round(optimal),
                    round(proposed)));
            String rationale = advice.rationale() == null ? "" : advice.rationale();
            checks.add(Graders.isTrue("rationale-spanish", Graders.fold(rationale).contains("parada"),
                    "names stops as \"parada N\""));
            List<Integer> mentioned = new ArrayList<>();
            Matcher matcher = STOP_MENTION.matcher(rationale);
            while (matcher.find()) {
                mentioned.add(Integer.parseInt(matcher.group(1)));
            }
            checks.add(Check.of("rationale-stops-exist", mentioned.stream().allMatch(n -> n >= 1 && n <= stops.size()),
                    "1.." + stops.size(), mentioned));
            checks.add(Graders.noLinks("rationale-no-links", rationale));
            context.judgeable("route", question.toString(), rationale);
        }
        return new Outcome(status, actual, checks);
    }

    /** Mock: the case's recorded {@code advice}, as ADR-030's provider would have returned it. */
    private static StopSequenceAdvisorPort replay(EvalContext context) {
        return new StopSequenceAdvisorPort() {
            @Override
            public void requireAvailable(CompanyScope scope) {
            }

            @Override
            public StopSequenceAdvice advise(CompanyScope scope, StopSequenceQuestion question) {
                Map<String, Object> recorded = context.port().nextScripted();
                if (recorded == null) {
                    throw new AdviceFailedException(AdviceFailedException.Reason.FAILED, "no recorded answer",
                            "claude-opus-5-5", 0, 0, null);
                }
                if (Json.has(recorded, "outcome")) {
                    throw new AdviceFailedException(AdviceFailedException.Reason.valueOf(Json.str(recorded, "outcome")),
                            "recorded outcome", "claude-opus-5-5", 900, 40, null);
                }
                Map<String, Object> advice = Json.map(recorded, "advice");
                List<Integer> sequence = new ArrayList<>();
                for (Object number : Json.list(advice, "sequence")) {
                    sequence.add(((Number) number).intValue());
                }
                String rationale = Json.str(advice, "rationale", "");
                long in = Math.round(AnthropicQuestionSize.of(question) / 3.5) + 400;
                long out = Math.round(rationale.length() / 3.0) + 800;
                context.recordExternal(new RecordingAiPort.Call("route", AiFeatures.ROUTE_STOP_SEQUENCE, null,
                        question.toString(), 0, 0, List.of(), AiOutcome.OK, rationale, List.of(), "claude-opus-5-5",
                        in, out, true, 0));
                return new StopSequenceAdvice(sequence, rationale, "claude-opus-5-5", in, out);
            }
        };
    }

    /** Live: the production provider, with its tokens and latency recorded for the report. */
    private static StopSequenceAdvisorPort recording(StopSequenceAdvisorPort real, EvalContext context) {
        return new StopSequenceAdvisorPort() {
            @Override
            public void requireAvailable(CompanyScope scope) {
                real.requireAvailable(scope);
            }

            @Override
            public StopSequenceAdvice advise(CompanyScope scope, StopSequenceQuestion question) {
                long started = System.nanoTime();
                StopSequenceAdvice advice = real.advise(scope, question);
                context.recordExternal(new RecordingAiPort.Call("route", AiFeatures.ROUTE_STOP_SEQUENCE, null,
                        question.toString(), 0, 0, List.of(), AiOutcome.OK, advice.rationale(), List.of(),
                        advice.model(), advice.inputTokens(), advice.outputTokens(), false,
                        (System.nanoTime() - started) / 1_000_000));
                return advice;
            }
        };
    }

    /** The size of the question as the provider writes it (numbers only), for the mock token estimate. */
    private static final class AnthropicQuestionSize {
        static int of(StopSequenceQuestion question) {
            int cells = question.distanceKm().size() * question.distanceKm().size();
            return 600 + question.stops().size() * 60 + cells * 7;
        }
    }

    private static GeoPoint point(List<?> pair) {
        return new GeoPoint(new BigDecimal(pair.get(0).toString()), new BigDecimal(pair.get(1).toString()));
    }

    private static List<List<BigDecimal>> matrix(List<Object> raw) {
        List<List<BigDecimal>> rows = new ArrayList<>();
        for (Object row : raw) {
            List<BigDecimal> cells = new ArrayList<>();
            for (Object cell : (List<?>) row) {
                cells.add(cell == null ? null : new BigDecimal(cell.toString()));
            }
            rows.add(cells);
        }
        return rows;
    }

    /** Great-circle distance x 1.25 (a road factor for Lima), 2 decimals; index 0 is the origin. */
    static List<List<BigDecimal>> matrix(GeoPoint origin, List<GeoPoint> stops) {
        List<GeoPoint> points = new ArrayList<>();
        points.add(origin);
        points.addAll(stops);
        List<List<BigDecimal>> rows = new ArrayList<>();
        for (GeoPoint from : points) {
            List<BigDecimal> cells = new ArrayList<>();
            for (GeoPoint to : points) {
                cells.add(BigDecimal.valueOf(haversineKm(from, to) * 1.25).setScale(2, RoundingMode.HALF_UP));
            }
            rows.add(cells);
        }
        return rows;
    }

    private static double haversineKm(GeoPoint a, GeoPoint b) {
        double lat1 = Math.toRadians(a.latitude().doubleValue());
        double lat2 = Math.toRadians(b.latitude().doubleValue());
        double dLat = lat2 - lat1;
        double dLng = Math.toRadians(b.longitude().doubleValue() - a.longitude().doubleValue());
        double h = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * 6371.0088 * Math.asin(Math.min(1, Math.sqrt(h)));
    }

    private static List<Integer> identity(int stops) {
        List<Integer> order = new ArrayList<>();
        for (int number = 1; number <= stops; number++) {
            order.add(number);
        }
        return order;
    }

    /** Open path from the origin through the stops in this order; an unmeasured leg counts as 1000 km. */
    static double length(List<List<BigDecimal>> matrix, List<Integer> order) {
        double total = 0;
        int from = 0;
        for (int stop : order) {
            BigDecimal leg = matrix.get(from).get(stop);
            total += leg == null ? 1000 : leg.doubleValue();
            from = stop;
        }
        return total;
    }

    /** Held-Karp over open paths from the origin: exact, fine up to ~15 stops. */
    static double optimal(List<List<BigDecimal>> matrix, int stops) {
        int full = 1 << stops;
        double[][] best = new double[full][stops];
        for (double[] row : best) {
            java.util.Arrays.fill(row, Double.MAX_VALUE);
        }
        for (int stop = 0; stop < stops; stop++) {
            best[1 << stop][stop] = leg(matrix, 0, stop + 1);
        }
        for (int set = 1; set < full; set++) {
            for (int last = 0; last < stops; last++) {
                if ((set & (1 << last)) == 0 || best[set][last] == Double.MAX_VALUE) {
                    continue;
                }
                for (int next = 0; next < stops; next++) {
                    if ((set & (1 << next)) != 0) {
                        continue;
                    }
                    int grown = set | (1 << next);
                    double candidate = best[set][last] + leg(matrix, last + 1, next + 1);
                    if (candidate < best[grown][next]) {
                        best[grown][next] = candidate;
                    }
                }
            }
        }
        double result = Double.MAX_VALUE;
        for (int last = 0; last < stops; last++) {
            result = Math.min(result, best[full - 1][last]);
        }
        return result;
    }

    private static double leg(List<List<BigDecimal>> matrix, int from, int to) {
        BigDecimal value = matrix.get(from).get(to);
        return value == null ? 1000 : value.doubleValue();
    }

    private static double round(double km) {
        return Math.round(km * 100) / 100.0;
    }
}
