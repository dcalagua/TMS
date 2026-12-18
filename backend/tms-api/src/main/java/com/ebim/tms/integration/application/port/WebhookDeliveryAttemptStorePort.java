package com.ebim.tms.integration.application.port;

import com.ebim.tms.integration.domain.WebhookDeliveryAttempt;
import java.util.List;
import java.util.UUID;

/**
 * Where the attempts of a webhook delivery are kept ({@code tms.webhook_delivery_attempt}). Implemented in
 * {@code infrastructure} over the JPA repository, with the repository's method names.
 */
public interface WebhookDeliveryAttemptStorePort {

    WebhookDeliveryAttempt save(WebhookDeliveryAttempt attempt);

    /** The attempts of a delivery the caller has already resolved under its company, in order. */
    List<WebhookDeliveryAttempt> findByWebhookDeliveryIdOrderByAttemptNumberAsc(UUID webhookDeliveryId);
}
