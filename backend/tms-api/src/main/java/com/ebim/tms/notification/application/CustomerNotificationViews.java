package com.ebim.tms.notification.application;

import com.ebim.tms.notification.domain.CustomerMessageTemplates;
import com.ebim.tms.notification.domain.CustomerNotification;
import com.ebim.tms.notification.domain.CustomerNotificationPolicy;
import com.ebim.tms.notification.domain.CustomerNotificationStatus;
import com.ebim.tms.notification.domain.MessageChannel;
import com.ebim.tms.notification.domain.RecipientRule;
import com.ebim.tms.notification.domain.SkipReason;
import com.ebim.tms.shared.notification.CustomerNoticeType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** The office API's shapes for customer notifications (V80, ADR-032). */
public final class CustomerNotificationViews {

    private CustomerNotificationViews() {
    }

    /** «Avisos al cliente»: the provider, the placeholder catalogue and the seven policies. */
    public record SettingsView(String provider, boolean providerReady, boolean dispatchEnabled,
            List<Placeholder> placeholders, List<PolicyView> policies) {
    }

    public record Placeholder(String key, String sample) {
    }

    /**
     * One event's policy. {@code configured=false} is an event with no row: off, with the built-in text.
     */
    public record PolicyView(CustomerNoticeType eventType, boolean configured, boolean enabled, MessageChannel channel,
            RecipientRule recipientRule, String templateBody, String defaultTemplateBody, String templateKey,
            boolean includeTrackingLink, Integer etaThresholdMinutes, Long version, OffsetDateTime updatedAt) {

        static PolicyView of(CustomerNotificationPolicy policy) {
            return new PolicyView(policy.eventType(), true, policy.enabled(), policy.channel(), policy.recipientRule(),
                    policy.templateBody(), CustomerMessageTemplates.defaultBody(policy.eventType()),
                    policy.templateKey(), policy.includeTrackingLink(),
                    policy.eventType() == CustomerNoticeType.ETA_UPDATED ? policy.effectiveEtaThresholdMinutes() : null,
                    policy.version(), policy.updatedAt());
        }

        static PolicyView unconfigured(CustomerNoticeType type) {
            return new PolicyView(type, false, false, MessageChannel.WHATSAPP, RecipientRule.ORDER_THEN_DESTINATION,
                    CustomerMessageTemplates.defaultBody(type), CustomerMessageTemplates.defaultBody(type), null, true,
                    type == CustomerNoticeType.ETA_UPDATED ? CustomerMessageTemplates.DEFAULT_ETA_THRESHOLD_MINUTES : null,
                    null, null);
        }
    }

    /** A whole policy, as the drawer saves it. */
    public record PolicyRequest(
            @NotNull Boolean enabled,
            @NotNull MessageChannel channel,
            @NotNull RecipientRule recipientRule,
            @NotBlank @Size(max = CustomerMessageTemplates.MAX_BODY_LENGTH) String templateBody,
            @Size(max = 100) @Pattern(regexp = "^[a-z0-9_]*$",
                    message = "must be the provider's template name: lower case letters, digits and _") String templateKey,
            Boolean includeTrackingLink,
            @Min(5) @Max(720) Integer etaThresholdMinutes,
            Long version) {
    }

    /** One message, as «Avisos enviados» and the order timeline show it. Never the full phone, never a token. */
    public record NotificationView(UUID id, UUID orderId, String orderNumber, UUID tripId, String shipmentNumber,
            UUID stopId, CustomerNoticeType eventType, MessageChannel channel, String recipientMasked,
            CustomerNotificationStatus status, SkipReason skipReason, String body, String provider,
            String providerMessageId, int attempts, String lastError, OffsetDateTime occurredAt,
            OffsetDateTime createdAt, OffsetDateTime sentAt, OffsetDateTime nextAttemptAt, boolean hasTrackingLink) {

        static NotificationView of(CustomerNotification row, String orderNumber) {
            return new NotificationView(row.id(), row.orderId(), orderNumber, row.tripId(), null, row.stopId(),
                    row.eventType(), row.channel(), row.recipientMasked(), row.status(), row.skipReason(), row.body(),
                    row.provider(), row.providerMessageId(), row.attempts(), row.lastError(), row.occurredAt(),
                    row.createdAt(), row.sentAt(),
                    row.status() == CustomerNotificationStatus.QUEUED ? row.nextAttemptAt() : null,
                    row.trackingLinkId() != null);
        }
    }

    /** History filters; dates are days in the company's zone, both inclusive. */
    public record NotificationFilter(CustomerNotificationStatus status, CustomerNoticeType eventType, UUID orderId,
            LocalDate from, LocalDate to) {
    }

    public record SummaryView(long queued, long sent, long failed, long skipped) {
    }

    /** The order's notice contact, with the destination's as the fallback the rule would use. */
    public record ContactView(UUID orderId, String phone, boolean optedOut, Long version, String destinationContactName,
            String destinationContactPhone) {
    }

    public record ContactRequest(@Size(max = 40) String phone, Boolean optedOut, Long version) {
    }
}
