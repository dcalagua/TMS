package com.ebim.tms.intelligence.application.driver;

import com.ebim.tms.intelligence.application.AiNarrationStatus;
import java.time.OffsetDateTime;
import java.util.List;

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
public record ProblemClassificationView(
        AiNarrationStatus aiStatus,
        String aiModel,
        ProblemContext context,
        String category,
        String description,
        String urgency,
        String confidence,
        List<String> allowed,
        OffsetDateTime generatedAt) {

    public ProblemClassificationView {
        allowed = List.copyOf(allowed);
    }
}
