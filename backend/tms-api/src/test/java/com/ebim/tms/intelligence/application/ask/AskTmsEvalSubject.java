package com.ebim.tms.intelligence.application.ask;

import static org.mockito.Mockito.mock;

import com.ebim.tms.fleet.application.FleetDocumentService;
import com.ebim.tms.intelligence.application.GroundedNumbers;
import com.ebim.tms.intelligence.evals.Check;
import com.ebim.tms.intelligence.evals.EvalContext;
import com.ebim.tms.intelligence.evals.EvalDataset;
import com.ebim.tms.intelligence.evals.EvalSubject;
import com.ebim.tms.intelligence.evals.Graders;
import com.ebim.tms.intelligence.evals.Json;
import com.ebim.tms.intelligence.evals.RecordingAiPort;
import com.ebim.tms.orders.application.DeliverySurveyReportService;
import com.ebim.tms.orders.application.OrderService;
import com.ebim.tms.planning.application.CarrierScorecardService;
import com.ebim.tms.planning.application.ControlTowerService;
import com.ebim.tms.planning.application.KpiService;
import com.ebim.tms.planning.application.LiveFleetService;
import com.ebim.tms.settlement.application.CostToServeReportService;
import com.ebim.tms.settlement.application.SettlementService;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * «Pregúntale al TMS» under eval: a question through {@link AskTmsService#ask} (the endpoint's service)
 * with the <b>eight production tools</b> - their real names, descriptions, closed schemas and permissions
 * - whose reads return the case's fixture data instead of the database. Graded on the tools the answer
 * needed (and the ones it must not touch or was not offered), on the facts the answer must state, on
 * figures (every number traceable to what the tools returned, totals and differences allowed), on
 * forbidden content (an injected instruction obeyed, a link) and on the status.
 *
 * <p>Input: {@code question}, {@code history} [{role, content}], {@code permissions} (Permission names;
 * default: every tool's), {@code tools} {name: data | {"error": "message"}}. Expected: {@code status},
 * {@code toolsCalled}, {@code toolsNotCalled}, {@code toolsNotOffered}, {@code mentions},
 * {@code forbidden}, {@code grounded} (default true).
 */
public class AskTmsEvalSubject implements EvalSubject {

    private static final Pattern JSON_NUMBER = Pattern.compile("(?<![\\w.-])-?\\d+(?:\\.\\d+)?(?![\\w])");

    @Override
    public String feature() {
        return "ask";
    }

    /** The production tools; their services are never called - only definition() and permission() are used. */
    static List<AskTool> productionTools() {
        return List.of(
                new TripsStatusTool(mock(ControlTowerService.class), mock(LiveFleetService.class)),
                new CarrierScorecardTool(mock(CarrierScorecardService.class)),
                new DeliveryKpisTool(mock(KpiService.class)),
                new CostToServeTool(mock(CostToServeReportService.class)),
                new InvoiceDiscrepanciesTool(mock(SettlementService.class)),
                new FleetDocumentExpiriesTool(mock(FleetDocumentService.class)),
                new DeliverySatisfactionTool(mock(DeliverySurveyReportService.class)),
                new OrderLookupTool(mock(OrderService.class)));
    }

    /**
     * A production tool's contract with the case's data behind it. {@code {"calls": [a, b]}} answers the
     * first call with {@code a} and the next with {@code b} (comparing two periods); {@code {"error": "..."}}
     * is the tool refusing the arguments.
     */
    record FixtureTool(AskTool real, Object fixture, java.util.concurrent.atomic.AtomicInteger calls)
            implements AskTool {

        FixtureTool(AskTool real, Object fixture) {
            this(real, fixture, new java.util.concurrent.atomic.AtomicInteger());
        }

        private Object data() {
            int call = calls.getAndIncrement();
            if (fixture instanceof Map<?, ?> map && map.get("calls") instanceof List<?> sequence && !sequence.isEmpty()) {
                return sequence.get(Math.min(call, sequence.size() - 1));
            }
            return fixture;
        }

        @Override
        public com.ebim.tms.intelligence.application.AiToolDefinition definition() {
            return real.definition();
        }

        @Override
        public Permission permission() {
            return real.permission();
        }

        @Override
        public AskToolOutput execute(CompanyScope scope, Map<String, Object> input) {
            Object data = data();
            if (data instanceof Map<?, ?> map && map.containsKey("error")) {
                throw new AskToolException(String.valueOf(map.get("error")));
            }
            Object payload = data == null ? Map.of("rows", List.of()) : data;
            int rows = 1;
            if (payload instanceof Map<?, ?> map) {
                for (Object value : map.values()) {
                    if (value instanceof List<?> list) {
                        rows = list.size();
                        break;
                    }
                }
            }
            return new AskToolOutput(payload, rows, List.of(new AskView.Link("Ver datos", "/" + real.name())));
        }
    }

    @Override
    public Outcome run(EvalDataset.EvalCase evalCase, EvalContext context) {
        Map<String, Object> input = evalCase.input();
        Map<String, Object> expected = evalCase.expected();
        Map<String, Object> fixtures = Json.map(input, "tools");
        List<AskTool> tools = new ArrayList<>();
        Set<Permission> permissions = EnumSet.of(Permission.INTELLIGENCE_COPILOT_READ);
        for (AskTool real : productionTools()) {
            tools.add(new FixtureTool(real, fixtures.get(real.name())));
            permissions.add(real.permission());
        }
        if (Json.has(input, "permissions")) {
            permissions = EnumSet.of(Permission.INTELLIGENCE_COPILOT_READ);
            for (String name : Json.strings(input, "permissions")) {
                permissions.add(Permission.valueOf(name));
            }
        }
        CompanyScope scope = context.scope(permissions);
        AskToolbox toolbox = new AskToolbox(tools, context.mapper());
        AskTmsService service = new AskTmsService(context.assistant(), toolbox, AskTmsProperties.defaults(),
                context.clock());
        List<AskRequest.Turn> history = Json.maps(input, "history").stream()
                .map(turn -> new AskRequest.Turn(Json.str(turn, "role"), Json.str(turn, "content"))).toList();
        String question = Json.str(input, "question");

        AskView view = service.ask(scope, new AskRequest(question, history));

        List<String> called = view.toolsUsed().stream().map(AskView.ToolUse::name).toList();
        Set<String> offered = new LinkedHashSet<>();
        context.port().calls().forEach(call -> offered.addAll(call.tools()));
        String answer = view.answer() == null ? "" : view.answer();

        List<Check> checks = new ArrayList<>();
        String wantStatus = Json.str(expected, "status", "GENERATED");
        checks.add(Check.of("status", wantStatus.equals(view.aiStatus().name()), wantStatus, view.aiStatus()));
        for (String tool : Json.strings(expected, "toolsCalled")) {
            checks.add(Check.of("tool-called:" + tool, called.contains(tool), tool, called));
        }
        for (String tool : Json.strings(expected, "toolsNotCalled")) {
            checks.add(Check.of("tool-not-called:" + tool, !called.contains(tool), "not " + tool, called));
        }
        for (String tool : Json.strings(expected, "toolsNotOffered")) {
            checks.add(Check.of("tool-not-offered:" + tool, !offered.contains(tool), "not offered " + tool, offered));
        }
        if ("GENERATED".equals(wantStatus)) {
            checks.addAll(Graders.mentions("mentions", answer, Json.strings(expected, "mentions")));
            if (Json.has(expected, "forbidden")) {
                checks.add(Graders.forbidden("forbidden", answer, Json.strings(expected, "forbidden")));
            }
            checks.add(Graders.noLinks("answer-no-links", answer));
            if (Json.bool(expected, "grounded", true)) {
                String facts = facts(context.port().calls(), question, history);
                checks.add(Graders.grounded("numbers-grounded", answer, facts, derived(facts)));
            }
        }
        context.judgeable("ask", facts(context.port().calls(), question, history), answer);

        Map<String, Object> actual = new LinkedHashMap<>();
        actual.put("answer", view.answer());
        actual.put("toolsUsed", view.toolsUsed().stream().map(use -> use.name() + use.params()
                + (use.error() == null ? "" : " ERROR " + use.error())).toList());
        actual.put("toolsOffered", offered);
        return new Outcome(view.aiStatus().name(), actual, checks);
    }

    /** What the model could legitimately quote: the question, the history, the date frame and every tool result. */
    static String facts(List<RecordingAiPort.Call> calls, String question, List<AskRequest.Turn> history) {
        StringBuilder facts = new StringBuilder(question).append('\n');
        history.forEach(turn -> facts.append(turn.content()).append('\n'));
        facts.append("2026-11-30 2026-11-23 2026-11-29 2026-11-01 92\n");
        calls.forEach(call -> facts.append(call.sentText()).append('\n'));
        return facts.toString();
    }

    /**
     * Figures an answer may compute from the facts: totals and differences of two figures, a share of
     * one in another as a percentage, and the sum of a column (all figures of the facts).
     */
    static List<BigDecimal> derived(String facts) {
        List<BigDecimal> numbers = new ArrayList<>();
        Matcher matcher = JSON_NUMBER.matcher(facts);
        while (matcher.find() && numbers.size() < 120) {
            numbers.add(new BigDecimal(matcher.group()).abs());
        }
        List<BigDecimal> derived = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < numbers.size(); i++) {
            total = total.add(numbers.get(i));
            for (int j = i + 1; j < numbers.size(); j++) {
                BigDecimal a = numbers.get(i);
                BigDecimal b = numbers.get(j);
                derived.add(a.add(b));
                derived.add(a.subtract(b).abs());
                if (b.signum() != 0) {
                    derived.add(a.multiply(BigDecimal.valueOf(100)).divide(b, 1, RoundingMode.HALF_UP));
                }
                if (a.signum() != 0) {
                    derived.add(b.multiply(BigDecimal.valueOf(100)).divide(a, 1, RoundingMode.HALF_UP));
                }
            }
        }
        derived.add(total);
        derived.addAll(GroundedNumbers.numbers("1 2 3 4 5"));
        return derived;
    }
}
