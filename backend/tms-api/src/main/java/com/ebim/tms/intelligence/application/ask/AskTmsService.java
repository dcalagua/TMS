package com.ebim.tms.intelligence.application.ask;

import com.ebim.tms.intelligence.application.AiAssistant;
import com.ebim.tms.intelligence.application.AiAvailability;
import com.ebim.tms.intelligence.application.AiBudgetExhaustedException;
import com.ebim.tms.intelligence.application.AiConversationRequest;
import com.ebim.tms.intelligence.application.AiFeatures;
import com.ebim.tms.intelligence.application.AiMessage;
import com.ebim.tms.intelligence.application.AiNarrationStatus;
import com.ebim.tms.intelligence.application.AiTextGuard;
import com.ebim.tms.intelligence.application.AiToolCall;
import com.ebim.tms.intelligence.application.AiToolDefinition;
import com.ebim.tms.intelligence.application.AiToolResult;
import com.ebim.tms.intelligence.application.AiTurn;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

/**
 * «Pregúntale al TMS» (ADR-035 addendum): a read-only conversational assistant over the company's
 * own data. The model chooses which tools to call; <b>code</b> decides which tools exist for this
 * caller, runs them under the caller's company and permissions, bounds every argument and every
 * loop, and builds the deep links. The model only reads and words.
 *
 * <h2>The loop</h2>
 * <ol>
 *   <li>one turn through {@link AiAssistant#converse} (switches, budget, ledger row);</li>
 *   <li>{@code refusal}, {@code max_tokens} or a failure: stop, say why - no tool of that turn runs;</li>
 *   <li>an answer: done;</li>
 *   <li>tool calls: the assistant turn is replayed as-is, every call is run through
 *       {@link AskToolbox#run}, and <em>all</em> results go back in one message;</li>
 *   <li>at most {@code tms.ai.ask.max-iterations} turns, and at most
 *       {@code tms.ai.ask.max-tokens-per-question} tokens: the last permitted turn is sent with tools
 *       forbidden, so the question ends with words instead of a dangling call.</li>
 * </ol>
 *
 * <p>Nothing is stored: the conversation lives in the client and comes back with each question.
 * Not transactional: each tool read opens its own read-only transaction inside the owning service,
 * and no model call happens inside one.
 */
@Service
public class AskTmsService {

    /** A concise answer is about 150 words; this bounds a runaway one. */
    static final int MAX_ANSWER_CHARS = 8000;

    private final AiAssistant assistant;
    private final AskToolbox toolbox;
    private final AskTmsProperties properties;
    private final Clock clock;

    public AskTmsService(AiAssistant assistant, AskToolbox toolbox, AskTmsProperties properties, Clock clock) {
        this.assistant = assistant;
        this.toolbox = toolbox;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Answers one question.
     *
     * @throws AiBudgetExhaustedException when the budget is spent before the first turn (429)
     */
    public AskView ask(CompanyScope scope, AskRequest request) {
        if (scope.isCarrierScoped()) {
            // A carrier user's world is one carrier's trips (ADR-018); none of these tools is scoped
            // that way, so the assistant is not theirs.
            throw new AccessDeniedException("The assistant is not available to carrier users.");
        }
        AiAvailability availability = assistant.availability(scope, AiFeatures.ASK_TMS);
        if (availability != AiAvailability.ENABLED) {
            return view(null, List.of(), Map.of(), AiNarrationStatus.of(availability), null);
        }

        List<AskTool> tools = toolbox.available(scope);
        List<AiToolDefinition> definitions = tools.stream().map(AskTool::definition).toList();
        String systemPrompt = AskPrompt.system(scope, tools);

        List<AiMessage> messages = new ArrayList<>(history(request.history()));
        messages.add(AiMessage.user(request.question().strip()));

        List<AskView.ToolUse> uses = new ArrayList<>();
        Map<String, AskView.Link> links = new LinkedHashMap<>();
        long tokens = 0;
        String model = null;

        int maxIterations = properties.maxIterations();
        java.time.Instant deadline = clock.instant().plus(properties.maxDuration());
        for (int iteration = 0; iteration < maxIterations; iteration++) {
            if (iteration > 0 && clock.instant().isAfter(deadline)) {
                // A slow provider or slow reads: stop starting turns rather than hold the request for minutes.
                return view(null, uses, links, AiNarrationStatus.TRUNCATED, model);
            }
            boolean finalTurn = iteration == maxIterations - 1 || tokens >= properties.maxTokensPerQuestion();
            AiConversationRequest turnRequest = new AiConversationRequest(AiFeatures.ASK_TMS, systemPrompt, messages,
                    definitions, !finalTurn && !definitions.isEmpty(), properties.turnEffort(),
                    properties.maxOutputTokens());
            AiTurn turn;
            try {
                turn = assistant.converse(scope, turnRequest);
            } catch (AiBudgetExhaustedException exhausted) {
                if (iteration == 0) {
                    throw exhausted;
                }
                return view(null, uses, links, AiNarrationStatus.BUDGET_EXHAUSTED, model);
            }
            tokens += turn.totalTokens();
            if (turn.model() != null) {
                model = turn.model();
            }
            if (!turn.isOk()) {
                return view(null, uses, links, AiNarrationStatus.of(turn.asResult()), model);
            }
            if (!turn.wantsTools()) {
                // Links are the screen's, built by code: whatever the model wrote as one is dropped (ADR-035).
                String answer = turn.text() == null ? "" : AiTextGuard.clean(turn.text(), MAX_ANSWER_CHARS);
                return answer.isEmpty() ? view(null, uses, links, AiNarrationStatus.FAILED, model)
                        : view(answer, uses, links, AiNarrationStatus.GENERATED, model);
            }
            if (finalTurn || turn.providerTurn() == null) {
                // Tools were forbidden on this turn and it asked anyway, or the adapter gave nothing
                // to replay: no answer within the bounds.
                return view(null, uses, links, AiNarrationStatus.TRUNCATED, model);
            }
            messages.add(new AiMessage.ProviderTurn(turn.providerTurn()));
            List<AiToolResult> results = new ArrayList<>();
            for (AiToolCall call : turn.toolCalls()) {
                AskToolbox.Execution execution = toolbox.run(scope, call);
                results.add(execution.result());
                uses.add(execution.use());
                execution.links().forEach(link -> links.putIfAbsent(link.path(), link));
            }
            messages.add(new AiMessage.ToolResults(results));
        }
        return view(null, uses, links, AiNarrationStatus.TRUNCATED, model);
    }

    /**
     * The client's history as alternating text turns, user first and assistant last, the newest
     * {@link AskRequest#MAX_HISTORY} kept. Anything out of order is dropped rather than rejected:
     * the history is context, not a contract.
     */
    static List<AiMessage> history(List<AskRequest.Turn> history) {
        List<AskRequest.Turn> recent = history.size() <= AskRequest.MAX_HISTORY ? history
                : history.subList(history.size() - AskRequest.MAX_HISTORY, history.size());
        List<AiMessage> messages = new ArrayList<>();
        String expected = "user";
        for (AskRequest.Turn turn : recent) {
            if (turn == null || turn.content() == null || turn.content().isBlank() || !expected.equals(turn.role())) {
                continue;
            }
            String text = turn.content().strip();
            if (text.length() > AskRequest.MAX_TURN_TEXT) {
                text = text.substring(0, AskRequest.MAX_TURN_TEXT);
            }
            messages.add("user".equals(expected) ? AiMessage.user(text) : AiMessage.assistant(text));
            expected = "user".equals(expected) ? "assistant" : "user";
        }
        if (!messages.isEmpty() && messages.get(messages.size() - 1) instanceof AiMessage.UserText) {
            messages.remove(messages.size() - 1);
        }
        return messages;
    }

    private AskView view(String answer, List<AskView.ToolUse> uses, Map<String, AskView.Link> links,
            AiNarrationStatus status, String model) {
        return new AskView(answer, uses, List.copyOf(links.values()), status,
                status == AiNarrationStatus.GENERATED ? model : null, OffsetDateTime.now(clock));
    }
}
