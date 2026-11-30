package com.ebim.tms.intelligence.application;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * The model asking to run one tool.
 *
 * @param id the provider's id for this call; the matching {@link AiToolResult} must carry it
 * @param name the tool's name
 * @param input the arguments, already parsed from JSON. Never trusted: every tool validates them
 *     again and takes the company from the authenticated request, never from here.
 */
public record AiToolCall(String id, String name, Map<String, Object> input) {

    public AiToolCall {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        // LinkedHashMap, not Map.copyOf: a JSON null argument is a legitimate "not given".
        input = input == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(input));
    }

    @Override
    public String toString() {
        return "AiToolCall[name=" + name + ", args=" + input.keySet() + "]";
    }
}
