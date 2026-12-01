package com.ebim.tms.notification.application;

import com.ebim.tms.notification.application.CustomerNotificationViews.ContactRequest;
import com.ebim.tms.notification.application.CustomerNotificationViews.ContactView;
import com.ebim.tms.notification.application.CustomerNotificationViews.NotificationFilter;
import com.ebim.tms.notification.application.CustomerNotificationViews.NotificationView;
import com.ebim.tms.notification.application.CustomerNotificationViews.Placeholder;
import com.ebim.tms.notification.application.CustomerNotificationViews.PolicyRequest;
import com.ebim.tms.notification.application.CustomerNotificationViews.PolicyView;
import com.ebim.tms.notification.application.CustomerNotificationViews.SettingsView;
import com.ebim.tms.notification.application.CustomerNotificationViews.SummaryView;
import com.ebim.tms.notification.domain.CustomerMessageTemplates;
import com.ebim.tms.notification.domain.CustomerNotification;
import com.ebim.tms.notification.domain.CustomerNotificationPolicy;
import com.ebim.tms.notification.domain.CustomerNotificationStatus;
import com.ebim.tms.notification.domain.EmailAddresses;
import com.ebim.tms.notification.domain.MessageChannel;
import com.ebim.tms.notification.domain.OrderNotificationContact;
import com.ebim.tms.notification.domain.PhoneNumbers;
import com.ebim.tms.notification.domain.WhatsAppTemplatePack;
import com.ebim.tms.notification.infrastructure.CustomerNotificationPolicyRepository;
import com.ebim.tms.notification.infrastructure.CustomerNotificationRepository;
import com.ebim.tms.notification.infrastructure.OrderNotificationContactRepository;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.notification.CustomerNoticeType;
import com.ebim.tms.shared.reference.DestinationLookupPort;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OrderReferencePort;
import com.ebim.tms.shared.reference.OrderReferencePort.OrderCostReference;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.settings.CompanySettingsPort;
import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The office side of customer notifications (V80, ADR-032 decision 6): the policies, the history, a retry,
 * and an order's notice contact. Every query names the company; RLS filters the same rows again.
 *
 * <p>Not audited through {@code tms.audit_event}: the policy rows carry who changed them last and when,
 * and the history is its own record. Widening the audit vocabulary would touch a constraint every parallel
 * migration restates (see ADR-032 consequences).
 */
@Service
public class CustomerNotificationService {

    private final CustomerNotificationPolicyRepository policies;
    private final CustomerNotificationRepository notifications;
    private final OrderNotificationContactRepository contacts;
    private final OrderReferencePort orders;
    private final DestinationLookupPort destinations;
    private final CompanySettingsPort settings;
    private final CustomerMessagingPort messaging;
    private final CustomerNotificationProperties properties;
    private final AuditActorProvider actors;
    private final Clock clock;

    public CustomerNotificationService(CustomerNotificationPolicyRepository policies,
            CustomerNotificationRepository notifications, OrderNotificationContactRepository contacts,
            OrderReferencePort orders, DestinationLookupPort destinations, CompanySettingsPort settings,
            CustomerMessagingPort messaging, CustomerNotificationProperties properties, AuditActorProvider actors,
            Clock clock) {
        this.policies = policies;
        this.notifications = notifications;
        this.contacts = contacts;
        this.orders = orders;
        this.destinations = destinations;
        this.settings = settings;
        this.messaging = messaging;
        this.properties = properties;
        this.actors = actors;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SettingsView settings(CompanyScope scope) {
        Map<CustomerNoticeType, CustomerNotificationPolicy> saved = policies.findByCompanyId(scope.companyId()).stream()
                .collect(Collectors.toMap(CustomerNotificationPolicy::eventType, policy -> policy));
        List<PolicyView> views = Arrays.stream(CustomerNoticeType.values())
                .map(type -> saved.containsKey(type) ? PolicyView.of(saved.get(type)) : PolicyView.unconfigured(type))
                .toList();
        List<Placeholder> placeholders = CustomerMessageTemplates.PLACEHOLDERS.entrySet().stream()
                .map(entry -> new Placeholder(entry.getKey(), entry.getValue()))
                .toList();
        return new SettingsView(messaging.provider(), messaging.isReady(), properties.dispatchEnabled(), placeholders,
                views, messaging.providerFor(MessageChannel.EMAIL), messaging.isReadyFor(MessageChannel.EMAIL));
    }

    @Transactional
    public PolicyView savePolicy(CompanyScope scope, CustomerNoticeType type, PolicyRequest request) {
        List<String> unknown = CustomerMessageTemplates.unknownPlaceholders(request.templateBody());
        if (!unknown.isEmpty()) {
            throw new InvalidRequestException("The template uses placeholders that do not exist: "
                    + unknown.stream().map(name -> "{{" + name + "}}").collect(Collectors.joining(", "))
                    + ". Available: " + String.join(", ", CustomerMessageTemplates.PLACEHOLDERS.keySet()) + ".");
        }
        List<MessageChannel> channels = request.requestedChannels().stream().distinct().toList();
        if (channels.isEmpty() || channels.contains(null)) {
            throw new InvalidRequestException("Choose at least one channel: WHATSAPP, SMS or EMAIL.");
        }
        String requestedKey = request.templateKey() == null || request.templateKey().isBlank() ? null
                : request.templateKey().trim();
        boolean linkOn = request.includeTrackingLink() == null || request.includeTrackingLink();
        if (!linkOn && channels.contains(MessageChannel.WHATSAPP) && WhatsAppTemplatePack.byName(requestedKey)
                .map(WhatsAppTemplatePack.Template::trackingButton).orElse(false)) {
            throw new InvalidRequestException("The WhatsApp template '" + requestedKey + "' carries the tracking "
                    + "button, so the tracking link must stay included. Turn the link on or use another template.");
        }
        UUID actorId = actors.requireAppUserId();
        OffsetDateTime now = now();
        CustomerNotificationPolicy policy = policies.findByCompanyIdAndEventType(scope.companyId(), type)
                .orElse(null);
        if (policy != null && request.version() != null && request.version() != policy.version()) {
            throw stale();
        }
        if (policy == null) {
            policy = new CustomerNotificationPolicy(scope.companyId(), type, actorId, now);
        }
        policy.configure(request.enabled(), channels, request.recipientRule(), request.templateBody().strip(),
                requestedKey, linkOn, request.etaThresholdMinutes(), actorId, now);
        try {
            return PolicyView.of(policies.saveAndFlush(policy));
        } catch (ObjectOptimisticLockingFailureException raced) {
            throw stale();
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationView> list(CompanyScope scope, NotificationFilter filter, PageQuery pageQuery) {
        Page<CustomerNotification> page = notifications.findAll(specification(scope, filter),
                PageRequest.of(pageQuery.pageNumber(), pageQuery.pageSize(),
                        Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        return PageResponse.of(toViews(scope, page.getContent()), pageQuery, page.getTotalElements());
    }

    @Transactional(readOnly = true)
    public SummaryView summary(CompanyScope scope, Integer days) {
        int window = days == null ? 7 : Math.max(1, Math.min(days, 90));
        OffsetDateTime since = scope.today().minusDays(window - 1L).atStartOfDay(scope.zoneId()).toOffsetDateTime();
        long queued = 0;
        long sent = 0;
        long failed = 0;
        long skipped = 0;
        for (Object[] row : notifications.countByStatusSince(scope.companyId(), since)) {
            long count = ((Number) row[1]).longValue();
            switch ((CustomerNotificationStatus) row[0]) {
                case QUEUED -> queued = count;
                case SENT -> sent = count;
                case FAILED -> failed = count;
                case SKIPPED -> skipped = count;
            }
        }
        return new SummaryView(queued, sent, failed, skipped);
    }

    /** A failed message goes back in the queue for a fresh round of attempts. */
    @Transactional
    public NotificationView retry(CompanyScope scope, UUID id) {
        CustomerNotification row = notifications.findByIdAndCompanyId(id, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Customer notification not found."));
        if (row.status() != CustomerNotificationStatus.FAILED) {
            throw new ConflictException("Only a failed message can be retried; this one is " + row.status() + ".");
        }
        row.requeue(now());
        CustomerNotification saved = notifications.saveAndFlush(row);
        return toViews(scope, List.of(saved)).getFirst();
    }

    @Transactional(readOnly = true)
    public ContactView contact(CompanyScope scope, UUID orderId) {
        OrderCostReference order = requireOrder(scope, orderId);
        return contactView(scope, order, contacts.findByOrderIdAndCompanyId(orderId, scope.companyId()).orElse(null));
    }

    @Transactional
    public ContactView saveContact(CompanyScope scope, UUID orderId, ContactRequest request) {
        OrderCostReference order = requireOrder(scope, orderId);
        String phone = request.phone() == null || request.phone().isBlank() ? null : request.phone().trim();
        if (phone != null && PhoneNumbers.toE164(phone, settings.settingsOf(scope.companyId()).defaultCountry())
                .isEmpty()) {
            throw new InvalidRequestException("'" + phone + "' is not a phone a message can be sent to. Use the "
                    + "international form, e.g. +51 987 654 321.");
        }
        String email = null;
        if (request.contactEmail() != null && !request.contactEmail().isBlank()) {
            email = EmailAddresses.normalize(request.contactEmail()).orElseThrow(() -> new InvalidRequestException("'"
                    + request.contactEmail().trim() + "' is not an email address a notice can be sent to."));
        }
        OrderNotificationContact contact = contacts.findByOrderIdAndCompanyId(orderId, scope.companyId())
                .orElse(null);
        if (contact != null && request.version() != null && request.version() != contact.version()) {
            throw stale();
        }
        if (contact == null) {
            contact = new OrderNotificationContact(orderId, scope.companyId());
        }
        contact.update(phone, email, Boolean.TRUE.equals(request.optedOut()), actors.requireAppUserId(), now());
        try {
            return contactView(scope, order, contacts.saveAndFlush(contact));
        } catch (ObjectOptimisticLockingFailureException raced) {
            throw stale();
        }
    }

    private ContactView contactView(CompanyScope scope, OrderCostReference order, OrderNotificationContact contact) {
        MasterReference destination = order.destinationId() == null ? null
                : destinations.findAllInCompany(Set.of(order.destinationId()), scope.companyId())
                        .get(order.destinationId());
        return new ContactView(order.orderId(), contact == null ? null : contact.phone(),
                contact != null && contact.optedOut(), contact == null ? null : contact.version(),
                destination == null ? null : destination.contactName(),
                destination == null ? null : destination.contactPhone(),
                contact == null ? null : contact.contactEmail(),
                destination == null ? null : destination.contactEmail());
    }

    private OrderCostReference requireOrder(CompanyScope scope, UUID orderId) {
        OrderCostReference order = orders.costReferencesOf(Set.of(orderId), scope.companyId()).get(orderId);
        if (order == null) {
            throw new ResourceNotFoundException("Order not found.");
        }
        return order;
    }

    private List<NotificationView> toViews(CompanyScope scope, List<CustomerNotification> rows) {
        Set<UUID> orderIds = rows.stream().map(CustomerNotification::orderId).collect(Collectors.toSet());
        Map<UUID, OrderCostReference> numbers = orderIds.isEmpty() ? Map.of()
                : orders.costReferencesOf(orderIds, scope.companyId());
        return rows.stream()
                .map(row -> {
                    OrderCostReference order = numbers.get(row.orderId());
                    return NotificationView.of(row, order == null ? null : order.orderNumber());
                })
                .toList();
    }

    private static Specification<CustomerNotification> specification(CompanyScope scope, NotificationFilter filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("companyId"), scope.companyId()));
            if (filter != null) {
                if (filter.status() != null) {
                    predicates.add(cb.equal(root.get("status"), filter.status()));
                }
                if (filter.eventType() != null) {
                    predicates.add(cb.equal(root.get("eventType"), filter.eventType()));
                }
                if (filter.orderId() != null) {
                    predicates.add(cb.equal(root.get("orderId"), filter.orderId()));
                }
                if (filter.from() != null) {
                    predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"),
                            filter.from().atStartOfDay(scope.zoneId()).toOffsetDateTime()));
                }
                if (filter.to() != null) {
                    predicates.add(cb.lessThan(root.get("createdAt"),
                            filter.to().plusDays(1).atStartOfDay(scope.zoneId()).toOffsetDateTime()));
                }
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static ConflictException stale() {
        return new ConflictException("This was changed by someone else since it was loaded. Reload and try again.");
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
