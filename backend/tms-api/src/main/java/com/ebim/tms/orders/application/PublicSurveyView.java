package com.ebim.tms.orders.application;

import java.time.OffsetDateTime;

/**
 * The answer to a survey submission (V80): what is on file for the order. {@code alreadySubmitted} is
 * true when an earlier submission was kept and this one changed nothing - the route is idempotent.
 */
public record PublicSurveyView(int rating, String comment, OffsetDateTime submittedAt, boolean alreadySubmitted) {
}
