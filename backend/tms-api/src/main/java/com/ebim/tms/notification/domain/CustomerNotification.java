package com.ebim.tms.notification.domain;

import com.ebim.tms.shared.notification.CustomerNoticeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * One message to one final customer about one order: outbox row and history entry at once (V80,
 * ADR-032). Inserted by {@code CustomerNotificationRecorder} with a single {@code ON CONFLICT DO NOTHING}
 * statement in the business transaction; composed, sent and recorded here by the worker.
 */
@Entity
@Table(name = "customer_notification")
public class CustomerNotification {

    /** Longest error text kept ({@code ck_customer_notification_last_error}). */
    public static final int MAX_ERROR_LENGTH = 500;

    /** Longest body kept ({@code ck_customer_notification_body}). */
    public static final int MAX_BODY_LENGTH = 2000;

    @Id
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "company_id", updatable = false, nullable = false)
    private UUID companyId;

    @Column(name = "order_id", updatable = false, nullable = false)
    private UUID orderId;

    @Column(name = "trip_id", updatable = false)
    private UUID tripId;

    @Column(name = "stop_id", updatable = false)
    private UUID stopId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", updatable = false, nullable = false)
    private CustomerNoticeType eventType;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false)
    private MessageChannel channel;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private CustomerNotificationStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "skip_reason")
    private SkipReason skipReason;

    @Column(name = "recipient_address")
    private String recipientAddress;

    @Column(name = "recipient_masked")
    private String recipientMasked;

    @Column(name = "body")
    private String body;

    @Column(name = "template_key")
    private String templateKey;

    @Column(name = "include_tracking_link", nullable = false)
    private boolean includeTrackingLink;

    @Column(name = "tracking_link_id")
    private UUID trackingLinkId;

    @Column(name = "eta_at", updatable = false)
    private OffsetDateTime etaAt;

    @Column(name = "window_from", updatable = false)
    private OffsetDateTime windowFrom;

    @Column(name = "window_to", updatable = false)
    private OffsetDateTime windowTo;

    @Column(name = "carrier_id", updatable = false)
    private UUID carrierId;

    @Column(name = "vehicle_id", updatable = false)
    private UUID vehicleId;

    @Column(name = "provider")
    private String provider;

    @Column(name = "provider_message_id")
    private String providerMessageId;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private OffsetDateTime nextAttemptAt;

    @Column(name = "last_error")
    private String lastError;

    @Column(name = "dedupe_key", updatable = false, nullable = false)
    private String dedupeKey;

    @Column(name = "occurred_at", updatable = false, nullable = false)
    private OffsetDateTime occurredAt;

    @Column(name = "created_at", updatable = false, nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "sent_at")
    private OffsetDateTime sentAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected CustomerNotification() {
        // JPA
    }

    /** The composed message: who it goes to and what it says (the link still literal). */
    public void compose(MessageChannel channel, String recipientAddress, String recipientMasked, String body,
            String templateKey, boolean includeTrackingLink, OffsetDateTime at) {
        this.channel = channel;
        this.recipientAddress = recipientAddress;
        this.recipientMasked = recipientMasked;
        this.body = truncate(body, MAX_BODY_LENGTH);
        this.templateKey = templateKey;
        this.includeTrackingLink = includeTrackingLink;
        this.updatedAt = at;
    }

    public void linkIssued(UUID trackingLinkId) {
        this.trackingLinkId = trackingLinkId;
    }

    /** Nothing to send, for good. Not counted as an attempt: no provider was asked. */
    public void skip(SkipReason reason, OffsetDateTime at) {
        this.status = CustomerNotificationStatus.SKIPPED;
        this.skipReason = reason;
        this.updatedAt = at;
    }

    public void sent(String provider, String providerMessageId, OffsetDateTime at) {
        this.attempts++;
        this.status = CustomerNotificationStatus.SENT;
        this.provider = provider;
        this.providerMessageId = truncate(providerMessageId, 200);
        this.sentAt = at;
        this.lastError = null;
        this.updatedAt = at;
    }

    /**
     * An attempt that did not go through.
     *
     * @param retryAt when to try again, or null when there is to be no other attempt - the row is then
     *     {@code FAILED} and only the office can put it back in the queue
     */
    public void attemptFailed(String provider, String error, OffsetDateTime at, OffsetDateTime retryAt) {
        this.attempts++;
        this.provider = provider;
        this.lastError = truncate(error, MAX_ERROR_LENGTH);
        this.updatedAt = at;
        if (retryAt == null) {
            this.status = CustomerNotificationStatus.FAILED;
        } else {
            this.nextAttemptAt = retryAt;
        }
    }

    /** A permanent failure before any provider was asked (the order vanished, the link could not be made). */
    public void failWithoutAttempt(String error, OffsetDateTime at) {
        this.status = CustomerNotificationStatus.FAILED;
        this.lastError = truncate(error, MAX_ERROR_LENGTH);
        this.updatedAt = at;
    }

    /** The office puts a failed message back in the queue: a fresh round of attempts, due now. */
    public void requeue(OffsetDateTime at) {
        if (status != CustomerNotificationStatus.FAILED) {
            throw new IllegalStateException("only a failed message can be retried");
        }
        this.status = CustomerNotificationStatus.QUEUED;
        this.attempts = 0;
        this.nextAttemptAt = at;
        this.updatedAt = at;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    public UUID id() {
        return id;
    }

    public UUID companyId() {
        return companyId;
    }

    public UUID orderId() {
        return orderId;
    }

    public UUID tripId() {
        return tripId;
    }

    public UUID stopId() {
        return stopId;
    }

    public CustomerNoticeType eventType() {
        return eventType;
    }

    public MessageChannel channel() {
        return channel;
    }

    public CustomerNotificationStatus status() {
        return status;
    }

    public SkipReason skipReason() {
        return skipReason;
    }

    public String recipientAddress() {
        return recipientAddress;
    }

    public String recipientMasked() {
        return recipientMasked;
    }

    public String body() {
        return body;
    }

    public String templateKey() {
        return templateKey;
    }

    public boolean includeTrackingLink() {
        return includeTrackingLink;
    }

    public UUID trackingLinkId() {
        return trackingLinkId;
    }

    public OffsetDateTime etaAt() {
        return etaAt;
    }

    public OffsetDateTime windowFrom() {
        return windowFrom;
    }

    public OffsetDateTime windowTo() {
        return windowTo;
    }

    public UUID carrierId() {
        return carrierId;
    }

    public UUID vehicleId() {
        return vehicleId;
    }

    public String provider() {
        return provider;
    }

    public String providerMessageId() {
        return providerMessageId;
    }

    public int attempts() {
        return attempts;
    }

    public OffsetDateTime nextAttemptAt() {
        return nextAttemptAt;
    }

    public String lastError() {
        return lastError;
    }

    public String dedupeKey() {
        return dedupeKey;
    }

    public OffsetDateTime occurredAt() {
        return occurredAt;
    }

    public OffsetDateTime createdAt() {
        return createdAt;
    }

    public OffsetDateTime sentAt() {
        return sentAt;
    }

    public long version() {
        return version;
    }
}
