package com.ebim.tms.intelligence.application.ask;

/**
 * A tool refused its arguments (out of bounds, malformed) or the caller's right to run it. The
 * message is returned to the model as an {@code is_error} tool result so it can correct itself;
 * it names the rule, never data.
 */
public class AskToolException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public AskToolException(String message) {
        super(message);
    }
}
