package com.ebim.tms.intelligence.application;

import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A read-only tool offered to the model (ADR-035 addendum, "Pregúntale al TMS").
 *
 * <p>Provider-neutral: the adapter turns it into the vendor's tool definition and always sends it
 * <b>strict</b> - the model's arguments are guaranteed to match {@link #inputSchema}. The schema must
 * therefore be an object schema with {@code additionalProperties: false}; the constructor refuses
 * one that is not, so a lax tool cannot be written by accident.
 *
 * @param name tool name as the model sees it ({@code ^[a-z][a-z0-9_]{2,63}$})
 * @param description when to call it - prescriptive, read by the model
 * @param inputSchema JSON schema of the arguments ({@code type: object}, closed)
 */
public record AiToolDefinition(String name, String description, Map<String, Object> inputSchema) {

    private static final Pattern NAME = Pattern.compile("^[a-z][a-z0-9_]{2,63}$");

    public AiToolDefinition {
        if (name == null || !NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("invalid tool name: " + name);
        }
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(inputSchema, "inputSchema");
        if (!"object".equals(inputSchema.get("type"))
                || !Boolean.FALSE.equals(inputSchema.get("additionalProperties"))) {
            throw new IllegalArgumentException("a tool schema must be a closed object (additionalProperties: false)");
        }
        inputSchema = Map.copyOf(inputSchema);
    }
}
