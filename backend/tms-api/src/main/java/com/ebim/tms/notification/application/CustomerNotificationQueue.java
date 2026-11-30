package com.ebim.tms.notification.application;

import com.ebim.tms.notification.application.CustomerMessagingPort.OutboundMessage;
import com.ebim.tms.notification.application.CustomerMessagingPort.SendResult;
import com.ebim.tms.notification.domain.CustomerMessageTemplates;
import com.ebim.tms.notification.domain.CustomerNotification;
import com.ebim.tms.notification.domain.CustomerNotificationPolicy;
import com.ebim.tms.notification.domain.CustomerNotificationStatus;
import com.ebim.tms.notification.domain.OrderNotificationContact;
import com.ebim.tms.notification.domain.PhoneNumbers;
import com.ebim.tms.notification.domain.SkipReason;
import com.ebim.tms.notification.infrastructure.CustomerNotificationOutbox;
import com.ebim.tms.notification.infrastructure.CustomerNotificationPolicyRepository;
import com.ebim.tms.notification.infrastructure.CustomerNotificationRepository;
import com.ebim.tms.notification.infrastructure.OrderNotificationContactRepository;
import com.ebim.tms.shared.notification.CustomerDisclosure;
import com.ebim.tms.shared.reference.CarrierLookupPort;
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

    private final CustomerNotificationOutbox outbox;
    private final CustomerNotificationRepository notifications;
    private final CustomerNotificationPolicyRepository policies;
    private final OrderNotificationContactRepository contacts;
    private final OrderReferencePort orders;
    private final DestinationLookupPort destinations;
    private final CarrierLookupPort carriers;
    private final VehicleLookupPort vehicles;
    private final CompanySettingsPort settings;
    private final TrackingLinkIssuerPort linkIssuer;
    private final CustomerMessagingPort messaging;
    private final CustomerNotificationProperties properties;
    private final Clock clock;

    public CustomerNotificationQueue(CustomerNotificationOutbox outbox, CustomerNotificationRepository notifications,
            CustomerNotificationPolicyRepository policies, OrderNotificationContactRepository contacts,
            OrderReferencePort orders, DestinationLookupPort destinations, CarrierLookupPort carriers,
            VehicleLookupPort vehicles, CompanySettingsPort settings, TrackingLinkIssuerPort linkIssuer,
            CustomerMessagingPort messaging, CustomerNotificationProperties properties, Clock clock) {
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
    public List<CustomerNotificationOutbox.Claimed> claim() {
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

        Optional<CustomerNotificationPolicy> foundPolicy =
                policies.findByCompanyIdAndEventType(companyId, row.eventType()).filter(CustomerNotificationPolicy::enabled);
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
        String raw = policy.recipientRule().pick(contact == null ? null : contact.phone(),
                destination == null ? null : destination.contactPhone());
        if (raw == null) {
            row.skip(SkipReason.NO_RECIPIENT, now);
            return Optional.empty();
        }
        Optional<String> phone = PhoneNumbers.toE164(raw, companySettings.defaultCountry());
        if (phone.isEmpty()) {
            row.skip(SkipReason.INVALID_PHONE, now);
            return Optional.empty();
        }
        if (!messaging.supports(policy.channel())) {
            row.skip(SkipReason.CHANNEL_NOT_SUPPORTED, now);
            return Optional.empty();
        }

        boolean destinationIsRecipient = contact == null || contact.phone() == null;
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

        String template = policy.templateBody();
        List<String> used = CustomerMessageTemplates.placeholdersIn(template);
        boolean wantsLink = policy.includeTrackingLink() && used.contains(CustomerMessageTemplates.LINK);
        String linkUrl = null;
        if (wantsLink) {
            Optional<TrackingLinkIssuerPort.IssuedLink> issued = linkIssuer.issueForNotification(companyId, row.orderId());
            if (issued.isEmpty()) {
                row.failWithoutAttempt("No tracking link could be issued for the order.", now);
                return Optional.empty();
            }
            row.linkIssued(issued.get().linkId());
            linkUrl = properties.publicBaseUrl() + issued.get().path();
        }
        Map<String, String> stored = new java.util.LinkedHashMap<>(values);
        stored.put(CustomerMessageTemplates.LINK, wantsLink ? CustomerMessageTemplates.LINK_REDACTED : null);
        values.put(CustomerMessageTemplates.LINK, linkUrl);

        String text = CustomerMessageTemplates.render(template, values);
        List<String> parameters = policy.templateKey() == null ? List.of()
                : used.stream().map(name -> values.getOrDefault(name, "")).toList();
        row.compose(policy.channel(), phone.get(), PhoneNumbers.mask(phone.get()),
                CustomerMessageTemplates.render(template, stored), policy.templateKey(), wantsLink, now);
        return Optional.of(new Prepared(row.id(), new OutboundMessage(policy.channel(), phone.get(), text,
                policy.templateKey(), parameters, row.id().toString())));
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
