package com.ebim.tms.notification.domain;

/**
 * Where one customer message is (V80, ADR-032). {@code QUEUED} until the worker has an answer:
 * {@code SENT} (the provider accepted it), {@code FAILED} (refused for good or retries exhausted - the
 * office may retry it), {@code SKIPPED} (nothing to send to, or the customer opted out).
 */
public enum CustomerNotificationStatus {
    QUEUED,
    SENT,
    FAILED,
    SKIPPED
}
