package com.ebim.tms.notification.domain;

import com.ebim.tms.shared.notification.CustomerNoticeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * What one company tells its customers when one lifecycle fact happens (V80, ADR-032). Sparse: an event
 * without a row is off.
 */
@Entity
@Table(name = "customer_notification_policy")
public class CustomerNotificationPolicy {

    @Id
    @GeneratedValue
    @UuidGenerator
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "company_id", updatable = false, nullable = false)
    private UUID companyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", updatable = false, nullable = false)
    private CustomerNoticeType eventType;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false)
    private MessageChannel channel;

    @Enumerated(EnumType.STRING)
    @Column(name = "recipient_rule", nullable = false)
    private RecipientRule recipientRule;

    @Column(name = "template_body", nullable = false)
    private String templateBody;

    @Column(name = "template_key")
    private String templateKey;

    @Column(name = "include_tracking_link", nullable = false)
    private boolean includeTrackingLink;

    @Column(name = "eta_threshold_minutes")
    private Integer etaThresholdMinutes;

    @Column(name = "created_at", updatable = false, nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected CustomerNotificationPolicy() {
        // JPA
    }

    public CustomerNotificationPolicy(UUID companyId, CustomerNoticeType eventType, UUID actorId, OffsetDateTime at) {
        this.companyId = Objects.requireNonNull(companyId, "companyId");
        this.eventType = Objects.requireNonNull(eventType, "eventType");
        this.createdAt = at;
        this.updatedAt = at;
        this.createdBy = actorId;
        this.updatedBy = actorId;
        this.channel = MessageChannel.WHATSAPP;
        this.recipientRule = RecipientRule.ORDER_THEN_DESTINATION;
        this.templateBody = CustomerMessageTemplates.defaultBody(eventType);
        this.includeTrackingLink = true;
    }

    /** Applies a whole new configuration. The caller has validated the template and the threshold. */
    public void configure(boolean enabled, MessageChannel channel, RecipientRule recipientRule, String templateBody,
            String templateKey, boolean includeTrackingLink, Integer etaThresholdMinutes, UUID actorId,
            OffsetDateTime at) {
        this.enabled = enabled;
        this.channel = Objects.requireNonNull(channel, "channel");
        this.recipientRule = Objects.requireNonNull(recipientRule, "recipientRule");
        this.templateBody = Objects.requireNonNull(templateBody, "templateBody");
        this.templateKey = templateKey;
        this.includeTrackingLink = includeTrackingLink;
        this.etaThresholdMinutes = eventType == CustomerNoticeType.ETA_UPDATED ? etaThresholdMinutes : null;
        this.updatedBy = actorId;
        this.updatedAt = at;
    }

    /** Minutes the estimate must move before ETA_UPDATED tells the customer again. */
    public int effectiveEtaThresholdMinutes() {
        return etaThresholdMinutes == null ? CustomerMessageTemplates.DEFAULT_ETA_THRESHOLD_MINUTES
                : etaThresholdMinutes;
    }

    public UUID id() {
        return id;
    }

    public UUID companyId() {
        return companyId;
    }

    public CustomerNoticeType eventType() {
        return eventType;
    }

    public boolean enabled() {
        return enabled;
    }

    public MessageChannel channel() {
        return channel;
    }

    public RecipientRule recipientRule() {
        return recipientRule;
    }

    public String templateBody() {
        return templateBody;
    }

    public String templateKey() {
        return templateKey;
    }

    public boolean includeTrackingLink() {
        return includeTrackingLink;
    }

    public Integer etaThresholdMinutes() {
        return etaThresholdMinutes;
    }

    public OffsetDateTime updatedAt() {
        return updatedAt;
    }

    public long version() {
        return version;
    }
}
