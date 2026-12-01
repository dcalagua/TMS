package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.notification.application.CustomerNotificationDispatchService;
import com.ebim.tms.notification.application.CustomerNotificationProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The timer behind the customer notification worker (V80, ADR-032). {@code fixedDelay}, for the reason
 * {@code WebhookDispatchScheduler} gives: a slow provider makes the passes rarer instead of overlapping.
 * {@code tms.customer-notifications.dispatch-enabled=false} stops it (the test profile does, and drives
 * the dispatcher by hand).
 */
@Component
public class CustomerNotificationDispatchScheduler {

    private static final Logger log = LoggerFactory.getLogger(CustomerNotificationDispatchScheduler.class);

    private final CustomerNotificationDispatchService dispatchService;
    private final CustomerNotificationProperties properties;

    public CustomerNotificationDispatchScheduler(CustomerNotificationDispatchService dispatchService,
            CustomerNotificationProperties properties) {
        this.dispatchService = dispatchService;
        this.properties = properties;
    }

    @Scheduled(
            fixedDelayString = "${tms.customer-notifications.poll-interval:10s}",
            initialDelayString = "${tms.customer-notifications.poll-interval:10s}")
    public void dispatchDue() {
        if (!properties.dispatchEnabled()) {
            return;
        }
        try {
            dispatchService.dispatchDue();
        } catch (RuntimeException failure) {
            log.error("A customer notification pass failed; the next pass retries the same messages", failure);
        }
    }
}
