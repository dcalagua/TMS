package com.ebim.tms.integration.infrastructure;

import com.ebim.tms.integration.application.port.WebhookDeliveryStorePort;
import com.ebim.tms.integration.domain.WebhookDelivery;
import com.ebim.tms.integration.domain.WebhookDeliveryStatus;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/**
 * {@link WebhookDeliveryStorePort} over Spring Data: a pass-through (J-02). {@link #findClaimedById} is the one
 * call of Spring Data's bare-id {@code findById} that {@code TenantScopedRepositoryTest} allows, and only
 * {@code WebhookDeliveryQueue} may reach it.
 */
@Component
public class WebhookDeliveryStoreAdapter implements WebhookDeliveryStorePort {

    private final WebhookDeliveryRepository deliveries;

    public WebhookDeliveryStoreAdapter(WebhookDeliveryRepository deliveries) {
        this.deliveries = deliveries;
    }

    @Override
    public Optional<WebhookDelivery> findByIdAndCompanyId(UUID id, UUID companyId) {
        return deliveries.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public WebhookDelivery saveAndFlush(WebhookDelivery delivery) {
        return deliveries.saveAndFlush(delivery);
    }

    @Override
    public List<DeliveryStatusCount> countByStatus(UUID companyId) {
        return deliveries.countByStatus(companyId);
    }

    @Override
    public Optional<OffsetDateTime> findOldestCreatedAt(UUID companyId, WebhookDeliveryStatus status) {
        return deliveries.findOldestCreatedAt(companyId, status);
    }

    @Override
    public long countInactiveSubscriptionsWithBacklog(UUID companyId, WebhookDeliveryStatus status) {
        return deliveries.countInactiveSubscriptionsWithBacklog(companyId, status);
    }

    @Override
    public List<WebhookDelivery> claimDue(OffsetDateTime now, int limit) {
        return deliveries.claimDue(now, PageRequest.of(0, limit));
    }

    @Override
    public Optional<WebhookDelivery> findClaimedById(UUID deliveryId) {
        return deliveries.findById(deliveryId);
    }

    @Override
    public PageResponse<WebhookDelivery> findPage(UUID companyId, UUID subscriptionId, WebhookDeliveryStatus status,
            List<SortTerm> order, int page, int size) {
        PageRequest request = SpringDataPages.request(page, size, order);
        Page<WebhookDelivery> found;
        if (subscriptionId == null && status == null) {
            found = deliveries.findByCompanyId(companyId, request);
        } else if (subscriptionId == null) {
            found = deliveries.findByCompanyIdAndStatus(companyId, status, request);
        } else if (status == null) {
            found = deliveries.findByCompanyIdAndSubscriptionId(companyId, subscriptionId, request);
        } else {
            found = deliveries.findByCompanyIdAndSubscriptionIdAndStatus(companyId, subscriptionId, status, request);
        }
        return SpringDataPages.response(found, page, size);
    }
}
