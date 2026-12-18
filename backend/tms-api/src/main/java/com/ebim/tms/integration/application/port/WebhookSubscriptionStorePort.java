package com.ebim.tms.integration.application.port;

import com.ebim.tms.integration.domain.WebhookSubscription;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where webhook subscriptions are kept ({@code tms.webhook_subscription}). Implemented in {@code infrastructure}
 * over the JPA repository, with the repository's method names.
 */
public interface WebhookSubscriptionStorePort {

    Optional<WebhookSubscription> findByIdAndCompanyId(UUID id, UUID companyId);

    boolean existsByCompanyIdAndName(UUID companyId, String name);

    boolean existsByCompanyIdAndNameAndIdNot(UUID companyId, String name, UUID id);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    WebhookSubscription saveAndFlush(WebhookSubscription subscription);

    /** One page of the company's subscriptions, in the order given (the service's decision). */
    PageResponse<WebhookSubscription> findPage(UUID companyId, List<SortTerm> order, int page, int size);
}
