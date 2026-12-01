package com.ebim.tms.intelligence.application.intake;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.Map;

/**
 * What the model read out of the text, in the shape of {@link #SCHEMA} (structured output). Every
 * value is a string as written - "" when the text does not say - and is parsed and checked by
 * {@link OrderDraftBuilder}, never trusted.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record Extraction(List<Order> orders, List<String> warnings) {

    static final List<String> CONFIDENCE = List.of("HIGH", "MEDIUM", "LOW");
    static final List<String> PRIORITIES = List.of("LOW", "NORMAL", "HIGH", "URGENT");

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Order(
            String originCode,
            String originName,
            String destinationCode,
            String destinationName,
            String customerName,
            String customerReference,
            String serviceDate,
            String priority,
            String windowStart,
            String windowEnd,
            String declaredWeightKg,
            String declaredPallets,
            List<Line> lines,
            String sourceExcerpt,
            Confidence confidence) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Line(String materialCode, String materialDescription, String quantity, String uom, String confidence) {
    }

    /** The model's own certainty per field family: HIGH (stated plainly), MEDIUM (inferred), LOW (guessed). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Confidence(String origin, String destination, String customer, String serviceDate, String window,
            String lines) {
    }

    private static Map<String, Object> string() {
        return Map.of("type", "string");
    }

    private static Map<String, Object> confidence() {
        return Map.of("type", "string", "enum", CONFIDENCE);
    }

    private static final Map<String, Object> LINE = Map.of(
            "type", "object",
            "properties", Map.of(
                    "materialCode", string(),
                    "materialDescription", string(),
                    "quantity", string(),
                    "uom", string(),
                    "confidence", confidence()),
            "required", List.of("materialCode", "materialDescription", "quantity", "uom", "confidence"),
            "additionalProperties", false);

    private static final Map<String, Object> CONFIDENCE_OBJECT = Map.of(
            "type", "object",
            "properties", Map.of(
                    "origin", confidence(),
                    "destination", confidence(),
                    "customer", confidence(),
                    "serviceDate", confidence(),
                    "window", confidence(),
                    "lines", confidence()),
            "required", List.of("origin", "destination", "customer", "serviceDate", "window", "lines"),
            "additionalProperties", false);

    private static final Map<String, Object> ORDER = Map.ofEntries(
            Map.entry("type", "object"),
            Map.entry("properties", Map.ofEntries(
                    Map.entry("originCode", string()),
                    Map.entry("originName", string()),
                    Map.entry("destinationCode", string()),
                    Map.entry("destinationName", string()),
                    Map.entry("customerName", string()),
                    Map.entry("customerReference", string()),
                    Map.entry("serviceDate", string()),
                    Map.entry("priority", Map.of("type", "string", "enum", PRIORITIES)),
                    Map.entry("windowStart", string()),
                    Map.entry("windowEnd", string()),
                    Map.entry("declaredWeightKg", string()),
                    Map.entry("declaredPallets", string()),
                    Map.entry("lines", Map.of("type", "array", "items", LINE)),
                    Map.entry("sourceExcerpt", string()),
                    Map.entry("confidence", CONFIDENCE_OBJECT))),
            Map.entry("required", List.of("originCode", "originName", "destinationCode", "destinationName",
                    "customerName", "customerReference", "serviceDate", "priority", "windowStart", "windowEnd",
                    "declaredWeightKg", "declaredPallets", "lines", "sourceExcerpt", "confidence")),
            Map.entry("additionalProperties", false));

    /** The structured-output schema: no numbers, no nulls - strings the Java side parses. */
    static final Map<String, Object> SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    "orders", Map.of("type", "array", "items", ORDER),
                    "warnings", Map.of("type", "array", "items", string())),
            "required", List.of("orders", "warnings"),
            "additionalProperties", false);
}
