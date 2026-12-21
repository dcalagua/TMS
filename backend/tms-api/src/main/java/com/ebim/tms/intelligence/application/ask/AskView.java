package com.ebim.tms.intelligence.application.ask;

import com.ebim.tms.intelligence.domain.AiNarrationStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The answer to one «Pregúntale al TMS» question (ADR-035 addendum).
 *
 * @param answer Spanish markdown written by the model; {@code null} unless {@code aiStatus} is
 *     {@code GENERATED}. Always AI-generated: the UI labels it so
 * @param toolsUsed every tool the model ran, with its validated arguments and how many rows it
 *     read - the transparency panel. Failed calls are listed too, with {@code error} set
 * @param links deep links to the screens that show the data the tools read; decided by code
 * @param aiStatus why there is or is not an answer
 * @param aiModel the model that answered, when one did
 */
@DeclaredNullability
public record AskView(
        @Nullable String answer,
        List<ToolUse> toolsUsed,
        List<Link> links,
        AiNarrationStatus aiStatus,
        @Nullable String aiModel,
        OffsetDateTime generatedAt) {

    public AskView {
        toolsUsed = List.copyOf(toolsUsed);
        links = List.copyOf(links);
    }

    /**
     * @param params the arguments the model passed (already bounded by the tool), never a company id
     * @param rowCount rows the tool returned; 0 on error
     * @param error the reason a call was refused or failed, or {@code null}
     */
    @DeclaredNullability
    public record ToolUse(String name, Map<String, Object> params, int rowCount, @Nullable String error) {
    }

    /** A screen of the app that shows the data behind the answer. {@code path} is an in-app route. */
    @DeclaredNullability
    public record Link(String label, String path) {
    }
}
