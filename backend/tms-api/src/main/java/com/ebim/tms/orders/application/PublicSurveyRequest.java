package com.ebim.tms.orders.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * What a customer may write through a tracking link (V80, ADR-029 addendum): a rating and a comment.
 * Nothing else is read from the body - no name, no phone, no order id; the link says which order.
 */
public record PublicSurveyRequest(
        @NotNull @Min(1) @Max(5) Integer rating,
        @Size(max = 500) String comment) {
}
