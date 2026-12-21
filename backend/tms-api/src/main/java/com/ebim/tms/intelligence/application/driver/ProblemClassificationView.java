package com.ebim.tms.intelligence.application.driver;

import com.ebim.tms.intelligence.domain.AiConfidence;
import com.ebim.tms.intelligence.domain.AiNarrationStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.OffsetDateTime;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A suggestion for the driver's form - never a report. The driver confirms (or changes) it and
 * submits through the portal's ordinary, offline-safe action.
 *
 * @param aiStatus {@code GENERATED} when there is a suggestion; any other value means none, and why
 * @param category the suggested value, always one of {@link #allowed}: a {@code TripExceptionType}
 *     for INCIDENT and STOP_FAILURE, a {@code DeliveryResult} for DELIVERY; {@code null} without one
 * @param description the driver's account cleaned up in plain Spanish, ready for the notes field
 * @param urgency {@code LOW | MEDIUM | HIGH} - how soon the office should look at it
 * @param confidence {@code LOW | MEDIUM | HIGH}
 * @param allowed the catalogue the suggestion was chosen from, for the form to check against
 */
@DeclaredNullability
public record ProblemClassificationView(
        AiNarrationStatus aiStatus,
        @Nullable String aiModel,
        ProblemContext context,
        @Nullable String category,
        @Nullable String description,
        @Nullable AiConfidence urgency,
        @Nullable AiConfidence confidence,
        List<String> allowed,
        OffsetDateTime generatedAt) {

    public ProblemClassificationView {
        allowed = List.copyOf(allowed);
    }
}
