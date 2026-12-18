package com.ebim.tms.integration.application.port;

import com.ebim.tms.integration.domain.WebhookDelivery;
import com.ebim.tms.integration.domain.WebhookDeliveryStatus;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where webhook deliveries are kept ({@code tms.webhook_delivery}). Implemented in {@code infrastructure} over
 * the JPA repository, with the repository's method names - except {@link #findClaimedById}, named for the one
 * caller it is meant for.
 *
 * <p>The administration finders carry a company predicate, as every finder in TMS does. {@link #claimDue} and
 * {@link #findClaimedById} are the dispatcher's, and deliberately cross-tenant.
 */
public interface WebhookDeliveryStorePort {

    Optional<WebhookDelivery> findByIdAndCompanyId(UUID id, UUID companyId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    WebhookDelivery saveAndFlush(WebhookDelivery delivery);

    /** How many deliveries are in each state right now, grouped in SQL. */
    List<DeliveryStatusCount> countByStatus(UUID companyId);

    /** The oldest delivery still in {@code status}, if any: the age of the queue. */
    Optional<OffsetDateTime> findOldestCreatedAt(UUID companyId, WebhookDeliveryStatus status);

    /** Subscriptions that are switched off and still have deliveries in {@code status} behind them. */
    long countInactiveSubscriptionsWithBacklog(UUID companyId, WebhookDeliveryStatus status);

    /**
     * The dispatcher's queue read: at most {@code limit} pending deliveries that are due, locked with
     * {@code SKIP LOCKED} so that no other instance takes the same ones. Cross-tenant on purpose: it runs on a
     * background thread with no security context so one worker drains every company's queue; the tenant travels
     * with each row.
     */
    List<WebhookDelivery> claimDue(OffsetDateTime now, int limit);

    /**
     * Re-reads, by its bare id, a delivery the dispatcher has <em>already claimed</em> through {@link #claimDue}.
     * The id never comes from a request. Only {@code WebhookDeliveryQueue} may call it
     * ({@code TenantScopedRepositoryTest}); every other read names the company.
     */
    Optional<WebhookDelivery> findClaimedById(UUID deliveryId);

    /**
     * One page of the company's deliveries, in the order given; narrowed to one subscription and/or one status
     * when they are not null (the caller has already checked the subscription is the company's).
     */
    PageResponse<WebhookDelivery> findPage(UUID companyId, UUID subscriptionId, WebhookDeliveryStatus status,
            List<SortTerm> order, int page, int size);

    /** One row of {@link #countByStatus}: a Spring Data interface projection, declared here. */
    interface DeliveryStatusCount {
        WebhookDeliveryStatus getStatus();

        long getDeliveryCount();
    }
}
