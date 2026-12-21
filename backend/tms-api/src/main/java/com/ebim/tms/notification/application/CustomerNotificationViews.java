package com.ebim.tms.notification.application;

import com.ebim.tms.notification.domain.CustomerMessageTemplates;
import com.ebim.tms.notification.domain.CustomerNotification;
import com.ebim.tms.notification.domain.CustomerNotificationPolicy;
import com.ebim.tms.notification.domain.CustomerNotificationStatus;
import com.ebim.tms.notification.domain.EmailTemplateKeys;
import com.ebim.tms.notification.domain.MessageChannel;
import com.ebim.tms.notification.domain.RecipientRule;
import com.ebim.tms.notification.domain.SkipReason;
import com.ebim.tms.notification.domain.WhatsAppTemplatePack;
import com.ebim.tms.shared.notification.CustomerNoticeType;
import com.ebim.tms.shared.openapi.DeclaredNullability;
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
import org.jspecify.annotations.Nullable;

/** The office API's shapes for customer notifications (V80, ADR-032). */
public final class CustomerNotificationViews {

    private CustomerNotificationViews() {
    }

    /**
     * «Avisos al cliente»: the providers, the placeholder catalogue and the seven policies. The email provider
     * (V86) is told apart from the phone one: MailHub or LOG.
     */
    @DeclaredNullability
    public record SettingsView(String provider, boolean providerReady, boolean dispatchEnabled,
            List<Placeholder> placeholders, List<PolicyView> policies, String emailProvider,
            boolean emailProviderReady) {
    }

    @DeclaredNullability
    public record Placeholder(String key, String sample) {
    }

    /**
     * One event's policy. {@code configured=false} is an event with no row: off, with the built-in text.
     */
    @DeclaredNullability
    public record PolicyView(CustomerNoticeType eventType, boolean configured, boolean enabled, MessageChannel channel,
            RecipientRule recipientRule, String templateBody, String defaultTemplateBody, @Nullable String templateKey,
            boolean includeTrackingLink, @Nullable Integer etaThresholdMinutes, @Nullable Long version,
            @Nullable OffsetDateTime updatedAt,
            List<MessageChannel> channels, String suggestedTemplateKey, String emailTemplateKey) {

        static PolicyView of(CustomerNotificationPolicy policy) {
            return new PolicyView(policy.eventType(), true, policy.enabled(), policy.channel(), policy.recipientRule(),
                    policy.templateBody(), CustomerMessageTemplates.defaultBody(policy.eventType()),
                    policy.templateKey(), policy.includeTrackingLink(),
                    policy.eventType() == CustomerNoticeType.ETA_UPDATED ? policy.effectiveEtaThresholdMinutes() : null,
                    policy.version(), policy.updatedAt(), policy.channels(),
                    WhatsAppTemplatePack.forEvent(policy.eventType()).name(),
                    EmailTemplateKeys.forEvent(policy.eventType()));
        }

        static PolicyView unconfigured(CustomerNoticeType type) {
            return new PolicyView(type, false, false, MessageChannel.WHATSAPP, RecipientRule.ORDER_THEN_DESTINATION,
                    CustomerMessageTemplates.defaultBody(type), CustomerMessageTemplates.defaultBody(type), null, true,
                    type == CustomerNoticeType.ETA_UPDATED ? CustomerMessageTemplates.DEFAULT_ETA_THRESHOLD_MINUTES : null,
                    null, null, List.of(MessageChannel.WHATSAPP), WhatsAppTemplatePack.forEvent(type).name(),
                    EmailTemplateKeys.forEvent(type));
        }
    }

    /**
     * A whole policy, as the drawer saves it. {@code channels} (V86) lists every channel; a V80 client that
     * sends only {@code channel} gets that one. At least one of the two is required.
     */
    public record PolicyRequest(
            @NotNull Boolean enabled,
            MessageChannel channel,
            @NotNull RecipientRule recipientRule,
            @NotBlank @Size(max = CustomerMessageTemplates.MAX_BODY_LENGTH) String templateBody,
            @Size(max = 100) @Pattern(regexp = "^[a-z0-9_]*$",
                    message = "must be the provider's template name: lower case letters, digits and _") String templateKey,
            Boolean includeTrackingLink,
            @Min(5) @Max(720) Integer etaThresholdMinutes,
            Long version,
            @Size(max = 3) List<MessageChannel> channels) {

        /** The V80 shape: one channel. */
        public PolicyRequest(Boolean enabled, MessageChannel channel, RecipientRule recipientRule, String templateBody,
                String templateKey, Boolean includeTrackingLink, Integer etaThresholdMinutes, Long version) {
            this(enabled, channel, recipientRule, templateBody, templateKey, includeTrackingLink, etaThresholdMinutes,
                    version, null);
        }

        /** The channels asked for: the list when given, else the single channel, else none. */
        public List<MessageChannel> requestedChannels() {
            if (channels != null && !channels.isEmpty()) {
                return channels;
            }
            return channel == null ? List.of() : List.of(channel);
        }
    }

    /** One message, as «Avisos enviados» and the order timeline show it. Never the full phone, never a token. */
    @DeclaredNullability
    public record NotificationView(UUID id, UUID orderId, @Nullable String orderNumber, @Nullable UUID tripId,
            @Nullable String shipmentNumber, @Nullable UUID stopId, CustomerNoticeType eventType,
            MessageChannel channel, @Nullable String recipientMasked, CustomerNotificationStatus status,
            @Nullable SkipReason skipReason, @Nullable String body, @Nullable String provider,
            @Nullable String providerMessageId, int attempts, @Nullable String lastError, OffsetDateTime occurredAt,
            OffsetDateTime createdAt, @Nullable OffsetDateTime sentAt, @Nullable OffsetDateTime nextAttemptAt,
            boolean hasTrackingLink) {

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

    @DeclaredNullability
    public record SummaryView(long queued, long sent, long failed, long skipped) {
    }

    /**
     * The order's notice contact, with the destination's as the fallback the rule would use. The two emails
     * are V86's.
     */
    @DeclaredNullability
    public record ContactView(UUID orderId, @Nullable String phone, boolean optedOut, @Nullable Long version,
            @Nullable String destinationContactName, @Nullable String destinationContactPhone,
            @Nullable String contactEmail, @Nullable String destinationContactEmail) {
    }

    public record ContactRequest(@Size(max = 40) String phone, Boolean optedOut, Long version,
            @Size(max = 254) String contactEmail) {

        /** The V80 shape, without an email. */
        public ContactRequest(String phone, Boolean optedOut, Long version) {
            this(phone, optedOut, version, null);
        }
    }
}
