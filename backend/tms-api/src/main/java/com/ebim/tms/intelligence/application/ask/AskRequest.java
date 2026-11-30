package com.ebim.tms.intelligence.application.ask;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * A question for «Pregúntale al TMS». The conversation is held by the client and sent back whole:
 * the server stores no conversation (ADR-035 addendum).
 *
 * @param question the new question
 * @param history the previous turns, oldest first, at most {@link #MAX_HISTORY} messages (six
 *     question/answer exchanges); only text - no tool data is replayed
 */
public record AskRequest(
        @NotBlank @Size(max = MAX_QUESTION) String question,
        @Size(max = MAX_HISTORY) List<@Valid @NotNull Turn> history) {

    public static final int MAX_QUESTION = 1000;
    public static final int MAX_HISTORY = 12;
    public static final int MAX_TURN_TEXT = 6000;

    public AskRequest {
        history = history == null ? List.of() : List.copyOf(history);
    }

    /** @param role {@code user} or {@code assistant} */
    public record Turn(
            @NotBlank @Pattern(regexp = "user|assistant") String role,
            @NotBlank @Size(max = MAX_TURN_TEXT) String content) {
    }
}
