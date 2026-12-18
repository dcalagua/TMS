package com.ebim.tms.integration.infrastructure;

import com.ebim.tms.integration.application.port.WebhookDeliveryAttemptStorePort;
import com.ebim.tms.integration.domain.WebhookDeliveryAttempt;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link WebhookDeliveryAttemptStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class WebhookDeliveryAttemptStoreAdapter implements WebhookDeliveryAttemptStorePort {

    private final WebhookDeliveryAttemptRepository attempts;

    public WebhookDeliveryAttemptStoreAdapter(WebhookDeliveryAttemptRepository attempts) {
        this.attempts = attempts;
    }

    @Override
    public WebhookDeliveryAttempt save(WebhookDeliveryAttempt attempt) {
        return attempts.save(attempt);
    }

    @Override
    public List<WebhookDeliveryAttempt> findByWebhookDeliveryIdOrderByAttemptNumberAsc(UUID webhookDeliveryId) {
        return attempts.findByWebhookDeliveryIdOrderByAttemptNumberAsc(webhookDeliveryId);
    }
}
