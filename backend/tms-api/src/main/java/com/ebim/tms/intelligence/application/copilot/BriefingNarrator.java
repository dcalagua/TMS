package com.ebim.tms.intelligence.application.copilot;

import com.ebim.tms.intelligence.application.AiFeatures;
import com.ebim.tms.intelligence.application.AiRequest;
import com.ebim.tms.intelligence.application.ContextHash;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * The briefing's prompt, its answer schema and the reading of the answer.
 *
 * <h2>What the model receives</h2>
 * The findings the rules already decided - code, plain meaning, severity, count and the worst few
 * references (shipment numbers, destination codes, document types). Not the raw tower: no
 * destination names, no plates, no driver names, no free-text incident notes. The model needs to
 * know what is wrong and how much, not who is involved.
 *
 * <h2>What it may answer</h2>
 * A JSON object (structured output): a 2-4 sentence shift summary and, per finding code, why it
 * matters and what to do. The schema's {@code code} enum is built from the findings actually sent,
 * and an answer for any other code is dropped on reading - the model cannot add a finding.
 */
@Component
public class BriefingNarrator {

    /** Bumped whenever the prompt changes, so cached prose written for an old prompt is not served. */
    static final String PROMPT_VERSION = "copilot-briefing-v2";

    static final String SYSTEM_PROMPT = """
            You are the shift copilot of a transport control tower in a TMS (transport management \
            system) used by dispatchers in Latin America.

            You receive a list of FINDINGS that deterministic rules have already decided, ranked from \
            most to least urgent, each with a severity and a count. Your only job is to put them into \
            words for the dispatcher starting or running the shift.

            Rules:
            - Write in clear, professional, neutral Latin American Spanish. Use "usted".
            - Use ONLY the facts given. Never invent shipments, numbers, causes, customers, times or \
            events that are not in the input. If a reason is unknown, do not guess one.
            - Do not change severities or the order of findings. The most urgent finding goes first \
            in the summary.
            - You recommend; a person decides. Never claim an action was taken, and never promise an \
            outcome.
            - "summary": the shift summary in 2 to 4 short sentences: what needs attention first and \
            how much is at stake overall. If there are no findings, say the operation looks under \
            control and what to keep an eye on.
            - For each finding code: "whyItMatters" is ONE sentence on the operational or customer \
            impact; "whatToDo" is one or two imperative sentences with the concrete next step.
            - DELAY_RISK is a prediction, not a fact: say "riesgo" or "probabilidad", never that a stop \
            is late. When its examples carry "factors", explain in plain Spanish the one or two that \
            weigh most (for example, that the trip's carrier has arrived late in that zone in 40 % of \
            past stops, or that legs into that destination run 25 % slower than planned), using only \
            the numbers given. The prediction never contacts a customer by itself; if warning the \
            customer is advisable, recommend that a person does it.
            - Keep it short: dispatchers read this between phone calls.""";

    private final ObjectMapper objectMapper;

    public BriefingNarrator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public AiRequest request(LocalDate date, List<Finding> findings) {
        return AiRequest.structured(AiFeatures.CONTROL_TOWER_BRIEFING, SYSTEM_PROMPT, userContent(date, findings),
                schema(findings), situation(date, findings));
    }

    /**
     * The cache key: the situation, not the facts. Two dispatchers looking at the same problems
     * read the same words - the same problem has to be told the same way.
     */
    static String situation(LocalDate date, List<Finding> findings) {
        StringBuilder canonical = new StringBuilder(PROMPT_VERSION).append('|').append(date);
        for (Finding finding : findings) {
            canonical.append('|').append(finding.code()).append(':').append(finding.severity()).append(':')
                    .append(finding.count());
            finding.items().forEach(item -> canonical.append(',').append(item.reference()).append('/')
                    .append(item.kind()).append('/').append(item.metric()));
        }
        return ContextHash.of(canonical.toString());
    }

    String userContent(LocalDate date, List<Finding> findings) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("operatingDate", date == null ? null : date.toString());
        List<Map<String, Object>> rows = new ArrayList<>();
        int rank = 1;
        for (Finding finding : findings) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("rank", rank++);
            row.put("code", finding.code().name());
            row.put("meaning", finding.code().meaning());
            row.put("severity", finding.severity().name());
            row.put("count", finding.count());
            List<Map<String, Object>> examples = new ArrayList<>();
            for (FindingItem item : finding.items()) {
                Map<String, Object> example = new LinkedHashMap<>();
                putIfPresent(example, "reference", item.reference());
                putIfPresent(example, "kind", item.kind());
                putIfPresent(example, "metric", item.metric());
                putIfPresent(example, "amount", item.amount());
                putIfPresent(example, "currency", item.currency());
                if (!item.factors().isEmpty()) {
                    example.put("factors", item.factors());
                }
                examples.add(example);
            }
            if (!examples.isEmpty()) {
                row.put("worstExamples", examples);
            }
            rows.add(row);
        }
        payload.put("findings", rows);
        payload.put("metricUnits", Map.of(
                "STOPS_PAST_WINDOW", "minutes past the service window",
                "DELAY_RISK", "predicted probability (%) of arriving after the window closes",
                "FLEET_DOCUMENTS_EXPIRED", "days to expiry (negative = already expired)",
                "FLEET_DOCUMENTS_EXPIRING", "days to expiry"));
        return "Findings for this shift (JSON):\n" + objectMapper.writeValueAsString(payload);
    }

    static Map<String, Object> schema(List<Finding> findings) {
        List<String> codes = findings.stream().map(finding -> finding.code().name()).distinct().toList();
        Map<String, Object> codeSchema = new LinkedHashMap<>();
        codeSchema.put("type", "string");
        if (!codes.isEmpty()) {
            codeSchema.put("enum", codes);
        }
        Map<String, Object> item = Map.of(
                "type", "object",
                "properties", Map.of(
                        "code", codeSchema,
                        "whyItMatters", Map.of("type", "string"),
                        "whatToDo", Map.of("type", "string")),
                "required", List.of("code", "whyItMatters", "whatToDo"),
                "additionalProperties", false);
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "summary", Map.of("type", "string"),
                        "findings", Map.of("type", "array", "items", item)),
                "required", List.of("summary", "findings"),
                "additionalProperties", false);
    }

    /** The model's answer, or empty when it is not the JSON the schema promised. */
    public Optional<Narration> read(String text, List<Finding> findings) {
        Narration narration;
        try {
            narration = objectMapper.readValue(text, Narration.class);
        } catch (RuntimeException unreadable) {
            return Optional.empty();
        }
        if (narration == null || narration.summary() == null || narration.summary().isBlank()) {
            return Optional.empty();
        }
        List<String> known = findings.stream().map(finding -> finding.code().name()).toList();
        Map<String, FindingNarration> byCode = new LinkedHashMap<>();
        if (narration.findings() != null) {
            for (FindingNarration entry : narration.findings()) {
                if (entry != null && entry.code() != null && known.contains(entry.code())) {
                    byCode.putIfAbsent(entry.code(), entry);
                }
            }
        }
        return Optional.of(new Narration(narration.summary().strip(), List.copyOf(byCode.values())));
    }

    private static void putIfPresent(Map<String, Object> target, String key, Object value) {
        if (value != null) {
            target.put(key, value);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Narration(String summary, List<FindingNarration> findings) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FindingNarration(String code, String whyItMatters, String whatToDo) {
    }
}
