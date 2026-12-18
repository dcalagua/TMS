package com.ebim.tms.notification.application;

import com.ebim.tms.notification.application.port.CustomerMessagingPort;
import com.ebim.tms.notification.application.port.CustomerMessagingPort.OutboundMessage;
import com.ebim.tms.notification.application.port.CustomerMessagingPort.SendResult;
import com.ebim.tms.notification.application.port.CustomerNotificationOutboxPort;
import com.ebim.tms.notification.application.port.CustomerNotificationPolicyStorePort;
import com.ebim.tms.notification.application.port.CustomerNotificationStorePort;
import com.ebim.tms.notification.application.port.OrderNotificationContactStorePort;
import com.ebim.tms.notification.domain.CustomerMessageTemplates;
import com.ebim.tms.notification.domain.CustomerNotification;
import com.ebim.tms.notification.domain.CustomerNotificationPolicy;
import com.ebim.tms.notification.domain.CustomerNotificationStatus;
import com.ebim.tms.notification.domain.EmailAddresses;
import com.ebim.tms.notification.domain.EmailTemplateKeys;
import com.ebim.tms.notification.domain.MessageChannel;
import com.ebim.tms.notification.domain.OrderNotificationContact;
import com.ebim.tms.notification.domain.PhoneNumbers;
import com.ebim.tms.notification.domain.SkipReason;
import com.ebim.tms.notification.domain.WhatsAppTemplatePack;
import com.ebim.tms.shared.notification.CustomerDisclosure;
import com.ebim.tms.shared.notification.CustomerNoticeType;
import com.ebim.tms.shared.reference.CarrierLookupPort;
import com.ebim.tms.shared.reference.CashCollectionLookupPort;
import com.ebim.tms.shared.reference.DestinationLookupPort;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OrderReferencePort;
import com.ebim.tms.shared.reference.OrderReferencePort.OrderCostReference;
import com.ebim.tms.shared.reference.TrackingLinkIssuerPort;
import com.ebim.tms.shared.reference.VehicleCapacityReference;
import com.ebim.tms.shared.reference.VehicleLookupPort;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.settings.CompanySettings;
import com.ebim.tms.shared.settings.CompanySettingsPort;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The database half of the customer notification worker (V80, ADR-032 decision 4): claim, compose,
 * record. Its own bean for the reason {@code WebhookDeliveryQueue} is one - {@code @Transactional} works
 * through a proxy - and with the same three-phase shape: no transaction spans the provider call.
 *
 * <p>{@link #claim} runs with no tenant bound (owner connection, explicit predicates). {@link #prepare}
 * and {@link #record} run under the company's {@code SystemJobAuthentication}, so the connection is
 * {@code tms_app} bound to that company and RLS filters every read again (ADR-005).
 */
@Service
public class CustomerNotificationQueue {

    private final CustomerNotificationOutboxPort outbox;
    private final CustomerNotificationStorePort notifications;
    private final CustomerNotificationPolicyStorePort policies;
    private final OrderNotificationContactStorePort contacts;
    private final OrderReferencePort orders;
    private final DestinationLookupPort destinations;
    private final CarrierLookupPort carriers;
    private final VehicleLookupPort vehicles;
    private final CompanySettingsPort settings;
    private final TrackingLinkIssuerPort linkIssuer;
    private final CustomerMessagingPort messaging;
    private final CustomerNotificationProperties properties;
    private final Clock clock;
    private final CashCollectionLookupPort collections;

    @SuppressWarnings("java:S107")
    public CustomerNotificationQueue(CustomerNotificationOutboxPort outbox, CustomerNotificationStorePort notifications,
            CustomerNotificationPolicyStorePort policies, OrderNotificationContactStorePort contacts,
            OrderReferencePort orders, DestinationLookupPort destinations, CarrierLookupPort carriers,
            VehicleLookupPort vehicles, CompanySettingsPort settings, TrackingLinkIssuerPort linkIssuer,
            CustomerMessagingPort messaging, CustomerNotificationProperties properties, Clock clock,
            CashCollectionLookupPort collections) {
        this.collections = collections;
        this.outbox = outbox;
        this.notifications = notifications;
        this.policies = policies;
        this.contacts = contacts;
        this.orders = orders;
        this.destinations = destinations;
        this.carriers = carriers;
        this.vehicles = vehicles;
        this.settings = settings;
        this.linkIssuer = linkIssuer;
        this.messaging = messaging;
        this.properties = properties;
        this.clock = clock;
    }

    /** Phase one: lease what is due, across every company, and commit before anything is sent. */
    @Transactional
    public List<CustomerNotificationOutboxPort.Claimed> claim() {
        OffsetDateTime now = now();
        OffsetDateTime leaseUntil = now.plus(properties.requestTimeout().multipliedBy(2)).plusMinutes(1);
        return outbox.claimDue(now, leaseUntil, properties.batchSize());
    }

    /** Pushes claimed rows out - their tenant is suspended or inactive. Nothing else changes. */
    @Transactional
    public void defer(Collection<UUID> ids, Duration by) {
        outbox.defer(ids, now().plus(by));
    }

    /** A message ready to leave. Carries the tracking link in clear - never logged, never returned. */
    public record Prepared(UUID id, OutboundMessage message) {

        @Override
        public String toString() {
            return "Prepared[id=" + id + "]";
        }
    }

    /**
     * Phase two (first half): decide whether there is anything to send and compose it - the policy as it
     * is now, the recipient, the words, and a fresh tracking link. A message with nobody to send to is
     * SKIPPED here and never reaches the provider.
     *
     * <p>Composed again on every attempt, so a corrected phone or template reaches a retry; the link too,
     * because its token cannot be recovered from the previous attempt (ADR-029 T2).
     */
    @Transactional
    public Optional<Prepared> prepare(CompanyScope scope, UUID id) {
        UUID companyId = scope.companyId();
        CustomerNotification row = notifications.findByIdAndCompanyId(id, companyId).orElse(null);
        if (row == null || row.status() != CustomerNotificationStatus.QUEUED) {
            return Optional.empty();
        }
        OffsetDateTime now = now();
        MessageChannel channel = row.channel();

        // Switched off, or this channel taken out of the policy (V86), since the fact.
        Optional<CustomerNotificationPolicy> foundPolicy = policies.findByCompanyIdAndEventType(companyId, row.eventType())
                .filter(CustomerNotificationPolicy::enabled)
                .filter(candidate -> candidate.sendsThrough(channel));
        if (foundPolicy.isEmpty()) {
            row.skip(SkipReason.POLICY_DISABLED, now);
            return Optional.empty();
        }
        CustomerNotificationPolicy policy = foundPolicy.get();

        OrderCostReference order = orders.costReferencesOf(Set.of(row.orderId()), companyId).get(row.orderId());
        if (order == null) {
            row.failWithoutAttempt("The order no longer exists in this company.", now);
            return Optional.empty();
        }
        MasterReference destination = order.destinationId() == null ? null
                : destinations.findAllInCompany(Set.of(order.destinationId()), companyId).get(order.destinationId());
        OrderNotificationContact contact = contacts.findByOrderIdAndCompanyId(row.orderId(), companyId).orElse(null);
        if (contact != null && contact.optedOut()) {
            row.skip(SkipReason.OPTED_OUT, now);
            return Optional.empty();
        }
        CompanySettings companySettings = settings.settingsOf(companyId);

        // The recipient: a phone for WhatsApp and SMS, an address for email (V86) - one rule picks either.
        String orderValue = contact == null ? null : channel.isPhone() ? contact.phone() : contact.contactEmail();
        String destinationValue = destination == null ? null
                : channel.isPhone() ? destination.contactPhone() : destination.contactEmail();
        String raw = policy.recipientRule().pick(orderValue, destinationValue);
        if (raw == null) {
            row.skip(SkipReason.NO_RECIPIENT, now);
            return Optional.empty();
        }
        Optional<String> address = channel.isPhone() ? PhoneNumbers.toE164(raw, companySettings.defaultCountry())
                : EmailAddresses.normalize(raw);
        if (address.isEmpty()) {
            row.skip(channel.isPhone() ? SkipReason.INVALID_PHONE : SkipReason.INVALID_EMAIL, now);
            return Optional.empty();
        }
        if (!messaging.supports(channel)) {
            row.skip(SkipReason.CHANNEL_NOT_SUPPORTED, now);
            return Optional.empty();
        }

        boolean destinationIsRecipient = orderValue == null || orderValue.isBlank();
        Map<String, String> values = CustomerMessageComposer.values(new CustomerMessageComposer.Facts(
                destinationIsRecipient && destination != null
                        ? CustomerMessageComposer.firstName(destination.contactName()) : null,
                order.customerName(),
                order.orderNumber(),
                order.customerReference(),
                scope.companyName(),
                destination == null ? null : destination.name(),
                carrierName(row.carrierId(), companyId),
                plate(row.vehicleId(), companyId, companySettings),
                row.windowFrom(), row.windowTo(), row.etaAt()), scope.zoneId(), scope.today());
        // V93 (ADR-041): on a delivery notice, what was collected at the door - read now, at send time, so a
        // payment recorded with the delivery is already there.
        if (row.eventType() == CustomerNoticeType.DELIVERED || row.eventType() == CustomerNoticeType.PARTIALLY_DELIVERED) {
            collections.collectedFor(row.orderId(), row.tripId(), companyId).ifPresent(collected -> {
                values.put(CustomerMessageTemplates.AMOUNT_COLLECTED, collected.paid().signum() > 0
                        ? CustomerDisclosure.money(collected.currency(), collected.paid()) : null);
                values.put(CustomerMessageTemplates.COLLECTION_SENTENCE, CustomerMessageComposer.collectionSentence(
                        collected.currency(), collected.paid(), collected.onCredit(), collected.methods()));
            });
        }

        String template = policy.templateBody();
        List<String> used = CustomerMessageTemplates.placeholdersIn(template);
        // A WhatsApp template of the pack (V86) fixes its own parameters and may carry the tracking URL
        // button, which needs the link whatever the text says; an email gets the link as a variable.
        Optional<WhatsAppTemplatePack.Template> packTemplate = channel == MessageChannel.WHATSAPP
                ? WhatsAppTemplatePack.byName(policy.templateKey()) : Optional.empty();
        boolean buttonWantsLink = packTemplate.map(WhatsAppTemplatePack.Template::trackingButton).orElse(false);
        // The receipt link is a tracking link with a suffix: issued only where the policy allows a link at all.
        boolean wantsReceipt = policy.includeTrackingLink() && (used.contains(CustomerMessageTemplates.RECEIPT_LINK)
                || (channel == MessageChannel.EMAIL && isDelivery(row.eventType())));
        boolean wantsLink = buttonWantsLink || wantsReceipt || (policy.includeTrackingLink()
                && (used.contains(CustomerMessageTemplates.LINK) || channel == MessageChannel.EMAIL));
        String linkUrl = null;
        String linkPath = null;
        if (wantsLink) {
            Optional<TrackingLinkIssuerPort.IssuedLink> issued = linkIssuer.issueForNotification(companyId, row.orderId());
            if (issued.isEmpty()) {
                row.failWithoutAttempt("No tracking link could be issued for the order.", now);
                return Optional.empty();
            }
            row.linkIssued(issued.get().linkId());
            linkPath = issued.get().path();
            linkUrl = properties.publicBaseUrl() + linkPath;
        }
        Map<String, String> stored = new java.util.LinkedHashMap<>(values);
        stored.put(CustomerMessageTemplates.LINK, wantsLink ? CustomerMessageTemplates.LINK_REDACTED : null);
        stored.put(CustomerMessageTemplates.RECEIPT_LINK, wantsReceipt ? CustomerMessageTemplates.RECEIPT_LINK_REDACTED
                : null);
        values.put(CustomerMessageTemplates.LINK, linkUrl);
        // The receipt is the tracking page's «Descargar constancia» (ADR-041 section 3): /t/<token>/constancia.
        values.put(CustomerMessageTemplates.RECEIPT_LINK, wantsReceipt && linkUrl != null ? linkUrl + "/constancia"
                : null);

        String text = CustomerMessageTemplates.render(template, values);
        String storedBody = CustomerMessageTemplates.render(template, stored);
        String to = address.get();
        String masked = channel.isPhone() ? PhoneNumbers.mask(to) : EmailAddresses.mask(to);

        if (channel == MessageChannel.EMAIL) {
            String emailTemplate = EmailTemplateKeys.forEvent(row.eventType());
            Map<String, String> variables = emailVariables(values, text, row, scope);
            row.compose(channel, to, masked, storedBody, emailTemplate, wantsLink, now);
            return Optional.of(new Prepared(row.id(), new OutboundMessage(channel, to, text, emailTemplate, List.of(),
                    row.id().toString(), variables, null)));
        }

        List<String> parameters;
        if (policy.templateKey() == null) {
            parameters = List.of();
        } else if (packTemplate.isPresent()) {
            parameters = packTemplate.get().bodyParameters().stream().map(name -> values.getOrDefault(name, "")).toList();
        } else {
            parameters = used.stream().map(name -> values.getOrDefault(name, "")).toList();
        }
        String buttonParameter = buttonWantsLink ? tokenOf(linkPath) : null;
        row.compose(channel, to, masked, storedBody, policy.templateKey(), wantsLink, now);
        return Optional.of(new Prepared(row.id(), new OutboundMessage(channel, to, text, policy.templateKey(),
                parameters, row.id().toString(), Map.of(), buttonParameter)));
    }

    /**
     * What a MailHub template is filled with (V86): every placeholder value, the link, the policy's text
     * rendered whole ({@code mensaje}) and the event, so one MailHub layout can serve every notice.
     */
    static Map<String, String> emailVariables(Map<String, String> values, String renderedText,
            CustomerNotification row, CompanyScope scope) {
        Map<String, String> variables = new java.util.LinkedHashMap<>();
        for (String name : EmailTemplateKeys.VARIABLES) {
            variables.put(name, "");
        }
        values.forEach((name, value) -> {
            if (variables.containsKey(name)) {
                variables.put(name, value == null ? "" : value);
            }
        });
        String window = CustomerMessageComposer.window(row.windowFrom(), row.windowTo(), scope.zoneId(), scope.today());
        variables.put("ventana", window == null ? variables.get("eta") : window);
        variables.put("mensaje", renderedText);
        variables.put("evento", row.eventType().name());
        return variables;
    }

    private static boolean isDelivery(CustomerNoticeType type) {
        return type == CustomerNoticeType.DELIVERED || type == CustomerNoticeType.PARTIALLY_DELIVERED;
    }

    /** {@code /t/<token>} becomes {@code <token>}: the suffix the template's URL button appends to its base. */
    static String tokenOf(String path) {
        if (path == null) {
            return null;
        }
        int slash = path.lastIndexOf('/');
        return slash < 0 ? path : path.substring(slash + 1);
    }

    /**
     * Phase three: what the provider said. {@code REQUIRES_NEW} and one call per message, so a failure
     * recording one does not undo the record of the others in the pass.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(CompanyScope scope, UUID id, String provider, SendResult result) {
        CustomerNotification row = notifications.findByIdAndCompanyId(id, scope.companyId()).orElse(null);
        if (row == null || row.status() != CustomerNotificationStatus.QUEUED) {
            return;
        }
        OffsetDateTime now = now();
        switch (result.outcome()) {
            case SENT -> row.sent(provider, result.providerMessageId(), now);
            case RETRYABLE -> row.attemptFailed(provider, result.error(), now,
                    nextAttemptAt(row.attempts() + 1, now).orElse(null));
            case PERMANENT -> row.attemptFailed(provider, result.error(), now, null);
        }
    }

    /**
     * Doubling from {@code retry-base-delay}, capped at {@code retry-max-delay}, nothing after
     * {@code max-attempts}: with the defaults roughly 0, 1, 3, 7 and 15 minutes, then FAILED.
     */
    Optional<OffsetDateTime> nextAttemptAt(int attemptsMade, OffsetDateTime now) {
        return backoff(attemptsMade, properties.maxAttempts(), properties.retryBaseDelay(),
                properties.retryMaxDelay()).map(now::plus);
    }

    static Optional<Duration> backoff(int attemptsMade, int maxAttempts, Duration base, Duration max) {
        if (attemptsMade < 1 || attemptsMade >= maxAttempts) {
            return Optional.empty();
        }
        Duration delay = Duration.ofSeconds(base.toSeconds() << Math.min(attemptsMade - 1, 20));
        return Optional.of(delay.compareTo(max) > 0 ? max : delay);
    }

    private String carrierName(UUID carrierId, UUID companyId) {
        if (carrierId == null) {
            return null;
        }
        MasterReference carrier = carriers.findAllInCompany(Set.of(carrierId), companyId).get(carrierId);
        return carrier == null ? null : carrier.name();
    }

    private String plate(UUID vehicleId, UUID companyId, CompanySettings companySettings) {
        if (vehicleId == null) {
            return null;
        }
        VehicleCapacityReference vehicle = vehicles.findAllInCompany(Set.of(vehicleId), companyId).get(vehicleId);
        return vehicle == null ? null
                : CustomerDisclosure.plate(vehicle.licensePlate(), companySettings.trackingPlateDisplay());
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
