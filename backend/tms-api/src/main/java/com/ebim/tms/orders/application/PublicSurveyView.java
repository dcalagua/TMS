package com.ebim.tms.orders.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.OffsetDateTime;
import org.jspecify.annotations.Nullable;

/**
 * The answer to a survey submission (V80): what is on file for the order. {@code alreadySubmitted} is
 * true when an earlier submission was kept and this one changed nothing - the route is idempotent.
 */
@DeclaredNullability
public record PublicSurveyView(int rating, @Nullable String comment, OffsetDateTime submittedAt,
        boolean alreadySubmitted) {
}
