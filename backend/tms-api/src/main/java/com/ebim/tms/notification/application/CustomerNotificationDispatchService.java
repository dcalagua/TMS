package com.ebim.tms.notification.application;

import com.ebim.tms.notification.application.CustomerNotificationQueue.Prepared;
import com.ebim.tms.notification.application.port.CustomerMessagingPort;
import com.ebim.tms.notification.application.port.CustomerMessagingPort.SendResult;
import com.ebim.tms.notification.application.port.CustomerNotificationOutboxPort.Claimed;
import com.ebim.tms.shared.security.CommercialAccessGate;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.CompanyScopeLoader;
import com.ebim.tms.shared.security.SystemJobAuthentication;
import com.ebim.tms.shared.security.TenantOperationGate;
import com.ebim.tms.shared.web.CorrelationId;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Drains the customer notification outbox (V80, ADR-032 decision 4): claim, then per company - bound to
 * it - compose, send and record each message.
 *
 * <ul>
 *   <li><b>No transaction spans the provider call.</b> The claim commits first; each compose and each
 *       record is a short transaction of its own.</li>
 *   <li><b>Several instances are safe.</b> {@code SKIP LOCKED} hands them disjoint batches and the lease
 *       covers the send. A node dying mid-send lets the lease lapse and the message be tried again: the
 *       delivery is at-least-once, and the row id travels as the provider's idempotency key where the
 *       provider has one.</li>
 *   <li><b>A suspended tenant sends nothing</b> (ADR-021), and neither does one whose commercial access
 *       is withdrawn (ADR-017): its rows are pushed out by {@code suspended-backoff}, untouched, and leave
 *       when the tenant is active again - a message is not lost because a contract lapsed for an hour.</li>
 * </ul>
 */
@Service
public class CustomerNotificationDispatchService {

    public static final String ACTOR_LABEL = "system:customer-notifications";

    private static final Logger log = LoggerFactory.getLogger(CustomerNotificationDispatchService.class);

    /** How far out the rows of an inactive company are pushed: it may be reactivated, or never. */
    private static final Duration INACTIVE_BACKOFF = Duration.ofHours(6);

    private final CustomerNotificationQueue queue;
    private final CustomerMessagingPort messaging;
    private final CompanyScopeLoader companyScopeLoader;
    private final ObjectProvider<TenantOperationGate> tenantOperationGate;
    private final ObjectProvider<CommercialAccessGate> commercialAccessGate;
    private final CustomerNotificationProperties properties;
    private final MeterRegistry meterRegistry;

    /**
     * One per provider attempt, tagged {@code outcome} ({@code sent} / {@code retryable} /
     * {@code permanent}) and {@code provider} (LOG, WHATSAPP_CLOUD, TWILIO, MAILHUB...). {@code permanent}
     * climbing is a template, a number or a credential the provider refuses; {@code retryable} climbing
     * with nothing {@code sent} is the provider down.
     */
    static final String ATTEMPTS_METRIC = "tms.customer_notification.attempts";

    public CustomerNotificationDispatchService(CustomerNotificationQueue queue, CustomerMessagingPort messaging,
            CompanyScopeLoader companyScopeLoader, ObjectProvider<TenantOperationGate> tenantOperationGate,
            ObjectProvider<CommercialAccessGate> commercialAccessGate, CustomerNotificationProperties properties,
            MeterRegistry meterRegistry) {
        this.queue = queue;
        this.messaging = messaging;
        this.companyScopeLoader = companyScopeLoader;
        this.tenantOperationGate = tenantOperationGate;
        this.commercialAccessGate = commercialAccessGate;
        this.properties = properties;
        this.meterRegistry = meterRegistry;
    }

    /** One pass. @return how many messages reached the provider. */
    public int dispatchDue() {
        return CorrelationId.withNewTrace(() -> {
            List<Claimed> claimed = queue.claim();
            if (claimed.isEmpty()) {
                return 0;
            }
            Map<UUID, List<UUID>> byCompany = new LinkedHashMap<>();
            claimed.forEach(row -> byCompany.computeIfAbsent(row.companyId(), key -> new ArrayList<>()).add(row.id()));
            int sent = 0;
            for (Map.Entry<UUID, List<UUID>> company : byCompany.entrySet()) {
                try {
                    sent += dispatchCompany(company.getKey(), company.getValue());
                } catch (RuntimeException failure) {
                    // One tenant's failure must not starve the others; its rows come back when the lease lapses.
                    log.error("Customer notifications of company {} failed this pass; the lease returns them",
                            company.getKey(), failure);
                }
            }
            return sent;
        });
    }

    private int dispatchCompany(UUID companyId, List<UUID> ids) {
        Optional<CompanyScope> loaded = companyScopeLoader.loadActiveCompanyScope(companyId);
        if (loaded.isEmpty()) {
            queue.defer(ids, INACTIVE_BACKOFF);
            return 0;
        }
        CompanyScope scope = loaded.get();
        return SystemJobAuthentication.runAs(scope, ACTOR_LABEL, () -> {
            if (heldBack(scope)) {
                queue.defer(ids, properties.suspendedBackoff());
                return 0;
            }
            int sent = 0;
            for (UUID id : ids) {
                try {
                    Optional<Prepared> prepared = queue.prepare(scope, id);
                    if (prepared.isEmpty()) {
                        continue;
                    }
                    String provider = messaging.providerFor(prepared.get().message().channel());
                    SendResult result = send(prepared.get());
                    queue.record(scope, id, provider, result);
                    Counter.builder(ATTEMPTS_METRIC)
                            .tag("outcome", result.outcome().name().toLowerCase(java.util.Locale.ROOT))
                            .tag("provider", provider == null ? "unknown" : provider)
                            .register(meterRegistry).increment();
                    sent++;
                } catch (RuntimeException failure) {
                    log.error("Customer notification {} could not be processed; the lease returns it", id, failure);
                }
            }
            return sent;
        });
    }

    private SendResult send(Prepared prepared) {
        try {
            return messaging.send(prepared.message());
        } catch (RuntimeException unexpected) {
            // An adapter defect is not the customer's problem to lose a message over: try again later.
            return SendResult.retryable("Unexpected " + unexpected.getClass().getSimpleName() + " from "
                    + messaging.providerFor(prepared.message().channel()));
        }
    }

    /** Suspended (ADR-021) or commercially withdrawn (ADR-017): nothing leaves for this tenant now. */
    private boolean heldBack(CompanyScope scope) {
        TenantOperationGate lifecycle = tenantOperationGate.getIfAvailable();
        if (lifecycle != null && lifecycle.currentSuspension(scope).isPresent()) {
            return true;
        }
        CommercialAccessGate commercial = commercialAccessGate.getIfAvailable();
        return commercial != null && !commercial.check(scope).allowed();
    }
}
