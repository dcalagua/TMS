package com.ebim.tms.integration.infrastructure;

import com.ebim.tms.integration.application.port.WebhookSubscriptionStorePort;
import com.ebim.tms.integration.domain.WebhookSubscription;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link WebhookSubscriptionStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class WebhookSubscriptionStoreAdapter implements WebhookSubscriptionStorePort {

    private final WebhookSubscriptionRepository subscriptions;

    public WebhookSubscriptionStoreAdapter(WebhookSubscriptionRepository subscriptions) {
        this.subscriptions = subscriptions;
    }

    @Override
    public Optional<WebhookSubscription> findByIdAndCompanyId(UUID id, UUID companyId) {
        return subscriptions.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public boolean existsByCompanyIdAndName(UUID companyId, String name) {
        return subscriptions.existsByCompanyIdAndName(companyId, name);
    }

    @Override
    public boolean existsByCompanyIdAndNameAndIdNot(UUID companyId, String name, UUID id) {
        return subscriptions.existsByCompanyIdAndNameAndIdNot(companyId, name, id);
    }

    @Override
    public WebhookSubscription saveAndFlush(WebhookSubscription subscription) {
        return subscriptions.saveAndFlush(subscription);
    }

    @Override
    public PageResponse<WebhookSubscription> findPage(UUID companyId, List<SortTerm> order, int page, int size) {
        return SpringDataPages.response(
                subscriptions.findByCompanyId(companyId, SpringDataPages.request(page, size, order)), page, size);
    }
}
