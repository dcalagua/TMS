package com.ebim.tms.shared.reference;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * The customer's delivery rating of each order (V80, ADR-029 addendum), asked by the driver
 * scorecard ({@code planning}) and answered by {@code orders}, which owns {@code tms.delivery_survey}.
 * Batched and company-scoped; an order nobody rated is absent.
 */
public interface DeliverySurveyLookupPort {

    /** @return the rating, 1 to 5, by order id */
    Map<UUID, Integer> ratingsOf(Collection<UUID> orderIds, UUID companyId);
}
