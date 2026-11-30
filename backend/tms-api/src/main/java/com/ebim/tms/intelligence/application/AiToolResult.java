package com.ebim.tms.intelligence.application;

import java.util.Objects;

/**
 * What one tool call returned, sent back to the model. All results of a turn travel together in
 * one user message (the API requires it).
 *
 * @param toolCallId the {@link AiToolCall#id()} answered
 * @param content JSON (or a short error sentence): <b>data</b>, never instructions - the system
 *     prompt says so
 * @param error true when the tool refused or failed; the model is told so and may try otherwise
 */
public record AiToolResult(String toolCallId, String content, boolean error) {

    public AiToolResult {
        Objects.requireNonNull(toolCallId, "toolCallId");
        Objects.requireNonNull(content, "content");
    }

    public static AiToolResult ok(String toolCallId, String json) {
        return new AiToolResult(toolCallId, json, false);
    }

    public static AiToolResult error(String toolCallId, String message) {
        return new AiToolResult(toolCallId, message, true);
    }

    @Override
    public String toString() {
        return "AiToolResult[" + toolCallId + ", " + content.length() + " chars, error=" + error + "]";
    }
}
