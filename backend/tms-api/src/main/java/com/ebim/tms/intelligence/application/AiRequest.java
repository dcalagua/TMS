package com.ebim.tms.intelligence.application;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A provider-neutral request to the model.
 *
 * @param feature metering code ({@link AiFeatures}); shape-checked
 * @param systemPrompt the instructions; never logged
 * @param content the user turn - text, image or PDF blocks
 * @param responseSchema a JSON schema the answer must follow (structured output), or {@code null}
 *     for free text. A feature whose output the UI parses always passes one.
 * @param effort thinking depth; {@code null} = the installation default ({@code tms.ai.effort})
 * @param maxOutputTokens output ceiling; {@code null} = {@code tms.ai.max-output-tokens}
 * @param cacheKey the situation this answer describes (a hash of the deterministic findings, not of
 *     the raw facts), or {@code null} to never cache. Same company + feature + key within the TTL is
 *     served from memory and costs nothing.
 */
public record AiRequest(
        String feature,
        String systemPrompt,
        List<AiContent> content,
        Map<String, Object> responseSchema,
        AiEffort effort,
        Integer maxOutputTokens,
        String cacheKey) {

    public AiRequest {
        if (!AiFeatures.isValid(feature)) {
            throw new IllegalArgumentException("invalid AI feature code: " + feature);
        }
        Objects.requireNonNull(systemPrompt, "systemPrompt");
        content = List.copyOf(content);
        if (content.isEmpty()) {
            throw new IllegalArgumentException("an AI request needs at least one content block");
        }
        responseSchema = responseSchema == null ? null : Map.copyOf(responseSchema);
    }

    /** A text-only request with a structured answer - the common case. */
    public static AiRequest structured(String feature, String systemPrompt, String userText,
            Map<String, Object> responseSchema, String cacheKey) {
        return new AiRequest(feature, systemPrompt, List.of(AiContent.text(userText)), responseSchema, null, null,
                cacheKey);
    }

    /** Prompts and payloads are tenant data: the string form names the feature and the sizes only. */
    @Override
    public String toString() {
        return "AiRequest[feature=" + feature + ", blocks=" + content.size()
                + ", structured=" + (responseSchema != null) + "]";
    }
}
