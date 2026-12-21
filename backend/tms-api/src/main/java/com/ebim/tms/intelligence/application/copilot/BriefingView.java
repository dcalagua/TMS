package com.ebim.tms.intelligence.application.copilot;

import com.ebim.tms.intelligence.domain.AiNarrationStatus;
import com.ebim.tms.intelligence.domain.copilot.FindingCode;
import com.ebim.tms.intelligence.domain.copilot.FindingItem;
import com.ebim.tms.intelligence.domain.copilot.FindingSeverity;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The control tower copilot's answer (IA-1).
 *
 * @param findings ranked, deterministic - always present, whatever happened to the AI
 * @param aiStatus whether the words below came from the model, and if not why
 * @param aiModel the model that wrote them, or {@code null}
 * @param aiCached served from the narration cache (same situation, no new call)
 * @param summary the model's shift summary in Spanish, or {@code null} without AI
 */
@DeclaredNullability
public record BriefingView(
        LocalDate date,
        OffsetDateTime generatedAt,
        List<FindingView> findings,
        AiNarrationStatus aiStatus,
        @Nullable String aiModel,
        boolean aiCached,
        @Nullable String summary) {

    public BriefingView {
        findings = List.copyOf(findings);
    }

    /**
     * One finding with its words.
     *
     * @param whyItMatters the model's sentence, or {@code null} without AI
     * @param whatToDo the model's next step, or {@code null} without AI (the screen then shows the
     *     finding's default next action)
     */
    @DeclaredNullability
    public record FindingView(
            FindingCode code,
            FindingSeverity severity,
            long count,
            String link,
            List<FindingItem> items,
            @Nullable String whyItMatters,
            @Nullable String whatToDo) {

        public FindingView {
            items = List.copyOf(items);
        }
    }
}
