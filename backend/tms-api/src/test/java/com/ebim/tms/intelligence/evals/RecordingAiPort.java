package com.ebim.tms.intelligence.evals;

import com.ebim.tms.intelligence.application.AiAssistPort;
import com.ebim.tms.intelligence.application.AiAvailability;
import com.ebim.tms.intelligence.application.AiContent;
import com.ebim.tms.intelligence.application.AiConversationRequest;
import com.ebim.tms.intelligence.application.AiMessage;
import com.ebim.tms.intelligence.application.AiOutcome;
import com.ebim.tms.intelligence.application.AiRequest;
import com.ebim.tms.intelligence.application.AiResult;
import com.ebim.tms.intelligence.application.AiToolCall;
import com.ebim.tms.intelligence.application.AiToolResult;
import com.ebim.tms.intelligence.application.AiTurn;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/**
 * The model behind the eval: replays the case's recorded answers ({@link EvalMode#MOCK}) or forwards to
 * the production adapter ({@link EvalMode#LIVE}), and in both cases records every call - what was sent
 * (for the "what leaves TMS" checks), what came back, tokens and latency.
 *
 * <p>Recorded answers, in {@code mock.responses}, one per model call, in order:
 * <ul>
 *   <li>{@code {"json": {...}}} - a structured answer (serialised as the model's text);</li>
 *   <li>{@code {"text": "..."}} - raw text (an unparseable answer, a markdown reply);</li>
 *   <li>{@code {"outcome": "REFUSED" | "CUT_OFF" | "FAILED"}} - a provider outcome;</li>
 *   <li>{@code {"toolCalls": [{"name": ..., "input": {...}}]}} or {@code {"answer": "..."}} - a turn of a
 *       tool conversation;</li>
 *   <li>optional {@code "usage": {"input": n, "output": n}}; otherwise tokens are estimated from sizes.</li>
 * </ul>
 * Running out of recorded answers is a harness error, never a model failure.
 */
public final class RecordingAiPort implements AiAssistPort {

    /** One model call as the eval saw it. */
    public record Call(String kind, String feature, String systemPrompt, String sentText, int images, int pdfs,
            List<String> tools, AiOutcome outcome, String responseText, List<AiToolCall> toolCalls, String model,
            long inputTokens, long outputTokens, boolean tokensEstimated, long latencyMs) {
    }

    private final EvalMode mode;
    private final AiAssistPort live;
    private final String model;
    private final Deque<Map<String, Object>> script;
    private final List<Call> calls = new ArrayList<>();
    private boolean exhausted;
    private String infraFailure;
    private int turnCounter;

    private RecordingAiPort(EvalMode mode, AiAssistPort live, String model, List<Map<String, Object>> script) {
        this.mode = mode;
        this.live = live;
        this.model = model;
        this.script = new ArrayDeque<>(script);
    }

    public static RecordingAiPort mock(List<Map<String, Object>> script, String model) {
        return new RecordingAiPort(EvalMode.MOCK, null, model, script);
    }

    public static RecordingAiPort live(AiAssistPort adapter) {
        return new RecordingAiPort(EvalMode.LIVE, adapter, adapter.model(), List.of());
    }

    public List<Call> calls() {
        return List.copyOf(calls);
    }

    /** The recorded answers ran out: the case's script does not match the feature's calls. */
    public boolean exhausted() {
        return exhausted;
    }

    public int unusedResponses() {
        return script.size();
    }

    /**
     * Mock only: the next recorded answer, for a model call made outside {@code AiAssistPort} (ADR-030's
     * route provider). {@code null} - and the case marked exhausted - when none is left.
     */
    public Map<String, Object> nextScripted() {
        Map<String, Object> next = script.pollFirst();
        if (next == null) {
            exhausted = true;
        }
        return next;
    }

    /**
     * Live only: the provider failed with an exception (timeout, 429/5xx after the retry) - a serving
     * problem, not the model's answer. The runner reports the case as ERROR, never as a graded failure.
     */
    public String infraFailure() {
        return infraFailure;
    }

    private void noteInfra(AiOutcome outcome, String reason) {
        if (outcome == AiOutcome.FAILED && reason != null && reason.endsWith("Exception") && infraFailure == null) {
            infraFailure = reason;
        }
    }

    @Override
    public AiAvailability availability() {
        return mode == EvalMode.LIVE ? live.availability() : AiAvailability.ENABLED;
    }

    @Override
    public String model() {
        return model;
    }

    @Override
    public AiResult complete(AiRequest request) {
        String sent = text(request.content());
        int images = (int) request.content().stream().filter(AiContent.Image.class::isInstance).count();
        int pdfs = (int) request.content().stream().filter(AiContent.Pdf.class::isInstance).count();
        long started = System.nanoTime();
        AiResult result;
        boolean estimated = false;
        if (mode == EvalMode.LIVE) {
            result = live.complete(request);
            noteInfra(result.outcome(), result.reason());
        } else {
            Map<String, Object> next = script.pollFirst();
            if (next == null) {
                exhausted = true;
                result = AiResult.notOk(AiOutcome.FAILED, model, 0, 0, "mock script exhausted");
            } else {
                String text = responseText(next);
                long in = usage(next, "input", estimateInput(request.systemPrompt(), sent, images, pdfs, null));
                long out = usage(next, "output", estimateOutput(text));
                estimated = !Json.has(next, "usage");
                String outcome = Json.str(next, "outcome");
                result = outcome == null || "OK".equals(outcome) ? AiResult.ok(text, model, in, out)
                        : AiResult.notOk(AiOutcome.valueOf(outcome), model, in, out, "recorded " + outcome);
            }
        }
        long latency = (System.nanoTime() - started) / 1_000_000;
        calls.add(new Call("complete", request.feature(), request.systemPrompt(), sent, images, pdfs, List.of(),
                result.outcome(), result.text(), List.of(), result.model(), result.inputTokens(),
                result.outputTokens(), estimated, mode == EvalMode.LIVE ? latency : 0));
        return result;
    }

    @Override
    public AiTurn converse(AiConversationRequest request) {
        StringBuilder sent = new StringBuilder();
        for (AiMessage message : request.messages()) {
            switch (message) {
                case AiMessage.UserText user -> sent.append(user.text()).append('\n');
                case AiMessage.AssistantText assistant -> sent.append(assistant.text()).append('\n');
                case AiMessage.ToolResults results -> {
                    for (AiToolResult result : results.results()) {
                        sent.append(result.content()).append('\n');
                    }
                }
                case AiMessage.ProviderTurn ignored -> { }
            }
        }
        List<String> tools = request.tools().stream().map(tool -> tool.name()).toList();
        long started = System.nanoTime();
        AiTurn turn;
        boolean estimated = false;
        if (mode == EvalMode.LIVE) {
            turn = live.converse(request);
            noteInfra(turn.outcome(), turn.reason());
        } else {
            Map<String, Object> next = script.pollFirst();
            if (next == null) {
                exhausted = true;
                turn = AiTurn.notOk(AiOutcome.FAILED, model, 0, 0, "mock script exhausted");
            } else {
                String toolText = Json.write(request.tools().stream().map(tool -> Map.of("name", tool.name(),
                        "description", tool.description(), "schema", tool.inputSchema())).toList());
                long in = usage(next, "input", estimateInput(request.systemPrompt(), sent.toString(), 0, 0, toolText));
                estimated = !Json.has(next, "usage");
                String outcome = Json.str(next, "outcome");
                if (outcome != null && !"OK".equals(outcome)) {
                    turn = AiTurn.notOk(AiOutcome.valueOf(outcome), model, in, usage(next, "output", 50), "recorded");
                } else if (Json.has(next, "toolCalls")) {
                    List<AiToolCall> calls = new ArrayList<>();
                    for (Map<String, Object> call : Json.maps(next, "toolCalls")) {
                        calls.add(new AiToolCall("toolu_eval_" + (++turnCounter), Json.str(call, "name"),
                                Json.map(call, "input")));
                    }
                    turn = AiTurn.toolUse(calls, "recorded-turn-" + turnCounter, model, in,
                            usage(next, "output", estimateOutput(Json.write(Json.list(next, "toolCalls")))));
                } else {
                    String answer = Json.str(next, "answer", "");
                    turn = AiTurn.answer(answer, model, in, usage(next, "output", estimateOutput(answer)));
                }
            }
        }
        long latency = (System.nanoTime() - started) / 1_000_000;
        calls.add(new Call("converse", request.feature(), request.systemPrompt(), sent.toString(), 0, 0, tools,
                turn.outcome(), turn.text(), turn.toolCalls(), turn.model(), turn.inputTokens(), turn.outputTokens(),
                estimated, mode == EvalMode.LIVE ? latency : 0));
        return turn;
    }

    private static String responseText(Map<String, Object> recorded) {
        if (Json.has(recorded, "json")) {
            return Json.write(recorded.get("json"));
        }
        return Json.str(recorded, "text", "");
    }

    private static long usage(Map<String, Object> recorded, String key, long fallback) {
        Long value = Json.lng(Json.map(recorded, "usage"), key);
        return value == null ? fallback : value;
    }

    /**
     * A rough input estimate (characters / 3.5, plus ~1 600 tokens per page image): used only for the
     * mock run's cost forecast of a live run, and labelled as an estimate wherever it is shown.
     */
    static long estimateInput(String system, String user, int images, int pdfs, String tools) {
        long chars = (system == null ? 0 : system.length()) + (user == null ? 0 : user.length())
                + (tools == null ? 0 : tools.length());
        return Math.round(chars / 3.5) + images * 1_600L + pdfs * 2_500L;
    }

    /** Output estimate: the answer's characters / 3, plus a thinking allowance at low effort. */
    static long estimateOutput(String text) {
        return Math.round((text == null ? 0 : text.length()) / 3.0) + 300;
    }

    private static String text(List<AiContent> content) {
        StringBuilder out = new StringBuilder();
        for (AiContent block : content) {
            if (block instanceof AiContent.Text text) {
                out.append(text.text()).append('\n');
            }
        }
        return out.toString();
    }
}
