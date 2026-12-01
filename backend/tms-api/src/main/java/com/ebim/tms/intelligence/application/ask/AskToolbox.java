package com.ebim.tms.intelligence.application.ask;

import com.ebim.tms.intelligence.application.AiToolCall;
import com.ebim.tms.intelligence.application.AiToolResult;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ProblemTypedException;
import com.ebim.tms.shared.security.CompanyScope;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * The registry and the gate of «Pregúntale al TMS»'s tools (ADR-035 addendum). Everything that
 * keeps the model inside the caller's rights happens here, in code, outside the model:
 *
 * <ol>
 *   <li>{@link #available}: the model is shown only the tools whose data family the caller may
 *       read ({@link AskTool#permission()} on the request's {@link CompanyScope});</li>
 *   <li>{@link #run}: the permission is checked <em>again</em> before running (the model could name a
 *       tool it was not shown), the company is the request's, the arguments are bounded by the
 *       tool, and any failure becomes an {@code is_error} result instead of an exception;</li>
 *   <li>the result is serialised compactly and capped; an oversized read is refused, not cut.</li>
 * </ol>
 */
@Component
public class AskToolbox {

    private static final Logger log = LoggerFactory.getLogger(AskToolbox.class);

    /** A tool result larger than this is refused: the tools are bounded, so this is only a backstop. */
    static final int MAX_RESULT_CHARS = 40_000;

    private final Map<String, AskTool> tools = new LinkedHashMap<>();
    private final ObjectMapper objectMapper;

    public AskToolbox(List<AskTool> tools, ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        for (AskTool tool : tools) {
            if (this.tools.putIfAbsent(tool.name(), tool) != null) {
                throw new IllegalStateException("two Ask TMS tools named " + tool.name());
            }
        }
    }

    /** The tools this caller may use, in registration order. */
    public List<AskTool> available(CompanyScope scope) {
        return tools.values().stream().filter(tool -> scope.has(tool.permission())).toList();
    }

    /**
     * Runs one call for the request's company. Never throws for the tool's sake: a refusal or a
     * failure is an error result the model reads.
     */
    public Execution run(CompanyScope scope, AiToolCall call) {
        AskTool tool = tools.get(call.name());
        if (tool == null) {
            return refused(call, "Unknown tool '" + call.name() + "'. Use only the tools you were given.");
        }
        if (!scope.has(tool.permission())) {
            return refused(call, "The user may not read this data (missing permission " + tool.permission().code()
                    + "). Tell the user this information is outside their access.");
        }
        AskToolOutput output;
        try {
            output = tool.execute(scope, call.input());
        } catch (AskToolException invalid) {
            return refused(call, invalid.getMessage());
        } catch (InvalidRequestException | ProblemTypedException rejected) {
            // The owning service's own validation (a range rule, a 404): its message is ours, not data.
            return refused(call, rejected.getMessage());
        } catch (RuntimeException failed) {
            log.warn("Ask TMS tool {} failed: {}", call.name(), failed.getClass().getSimpleName());
            return refused(call, "The read failed on the server. Answer with what you have and say this part "
                    + "could not be read.");
        }
        String json;
        try {
            json = objectMapper.writeValueAsString(output.data());
        } catch (RuntimeException unserialisable) {
            log.warn("Ask TMS tool {} returned unserialisable data: {}", call.name(),
                    unserialisable.getClass().getSimpleName());
            return refused(call, "The read failed on the server.");
        }
        if (json.length() > MAX_RESULT_CHARS) {
            return refused(call, "The result is too large. Ask for a shorter range or fewer rows.");
        }
        return new Execution(AiToolResult.ok(call.id(), json),
                new AskView.ToolUse(call.name(), call.input(), output.rowCount(), null), output.links());
    }

    private static Execution refused(AiToolCall call, String message) {
        return new Execution(AiToolResult.error(call.id(), message),
                new AskView.ToolUse(call.name(), call.input(), 0, message), List.of());
    }

    /** One call's result for the model, its line in the transparency panel, and its links. */
    public record Execution(AiToolResult result, AskView.ToolUse use, List<AskView.Link> links) {
    }
}
