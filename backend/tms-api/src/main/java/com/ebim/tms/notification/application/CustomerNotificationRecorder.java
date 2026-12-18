package com.ebim.tms.notification.application;

import com.ebim.tms.notification.application.port.CustomerNotificationOutboxPort;
import com.ebim.tms.notification.application.port.CustomerNotificationOutboxPort.EnabledPolicy;
import com.ebim.tms.notification.domain.CustomerMessageTemplates;
import com.ebim.tms.shared.notification.CustomerNotice;
import com.ebim.tms.shared.notification.CustomerNoticeType;
import com.ebim.tms.shared.notification.CustomerNotificationPublisher;
import com.ebim.tms.shared.security.CompanyScope;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The only implementation of {@link CustomerNotificationPublisher} (V80, ADR-032 decision 3): queues one
 * outbox row per notice whose policy is on, in the caller's transaction, inside a savepoint.
 *
 * <p>What it does in the business transaction is deliberately small - read the company's enabled
 * policies, and for an ETA change the last estimate given, then one {@code INSERT ... ON CONFLICT DO
 * NOTHING} per notice, all through JDBC so the caller's persistence context is never flushed into the
 * savepoint. Everything that could be slow or fail for reasons of its own (the order, the recipient, the
 * tracking link, the provider) happens in the worker, after the commit.
 *
 * <p>A carrier-portal session (ADR-018, V70) may raise notices too: V80's carrier policies let it read the
 * policies and insert into the outbox, and nothing else.
 */
@Service
public class CustomerNotificationRecorder implements CustomerNotificationPublisher {

    private static final Logger log = LoggerFactory.getLogger(CustomerNotificationRecorder.class);

    /** Messages written to the outbox in the business transaction. */
    static final String QUEUED_METRIC = "tms.customer_notification.queued";

    /** Outbox inserts that failed; the business change still stood (ADR-032 decision 3). */
    static final String QUEUE_FAILED_METRIC = "tms.customer_notification.queue_failed";

    private final CustomerNotificationOutboxPort outbox;
    private final MeterRegistry meterRegistry;

    public CustomerNotificationRecorder(CustomerNotificationOutboxPort outbox, MeterRegistry meterRegistry) {
        this.outbox = outbox;
        this.meterRegistry = meterRegistry;
    }

    @Override
    public void publish(CompanyScope scope, List<CustomerNotice> notices) {
        if (scope == null || notices == null || notices.isEmpty()) {
            return;
        }
        try {
            int queued = outbox.inSavepoint(() -> queue(scope, notices));
            if (queued > 0) {
                meterRegistry.counter(QUEUED_METRIC).increment(queued);
            }
        } catch (RuntimeException failure) {
            // The by-product never takes the fact down with it (ADR-032 decision 3). The savepoint has
            // already undone whatever this got as far as writing.
            meterRegistry.counter(QUEUE_FAILED_METRIC).increment();
            log.warn("Customer notifications for company {} could not be queued; the business change stands",
                    scope.companyId(), failure);
        }
    }

    private int queue(CompanyScope scope, List<CustomerNotice> notices) {
        Map<String, EnabledPolicy> enabled = new HashMap<>();
        for (EnabledPolicy policy : outbox.enabledPolicies(scope.companyId())) {
            enabled.put(policy.eventType(), policy);
        }
        if (enabled.isEmpty()) {
            return 0;
        }
        int queued = 0;
        for (CustomerNotice notice : notices) {
            EnabledPolicy policy = enabled.get(notice.type().name());
            if (policy == null || !worthTelling(scope, notice, policy)) {
                continue;
            }
            // One message per channel of the policy (V86): WhatsApp and email are two messages, each with its
            // own status, retries and history line.
            for (String channel : policy.channels()) {
                boolean written = outbox.insertIfAbsent(new CustomerNotificationOutboxPort.NewMessage(
                        scope.companyId(), notice.orderId(), notice.tripId(), notice.stopId(), notice.type().name(),
                        channel, policy.includeTrackingLink(), notice.etaArrivalAt(), notice.windowFrom(),
                        notice.windowTo(), notice.carrierId(), notice.vehicleId(),
                        dedupeKey(notice.dedupeKey(), channel), notice.occurredAt()));
                if (written) {
                    queued++;
                }
            }
        }
        return queued;
    }

    /**
     * The fact's key for one channel. WhatsApp keeps V80's bare key, so a fact queued before V86 and retried
     * after it still queues once; every other channel appends its name.
     */
    static String dedupeKey(String factKey, String channel) {
        return "WHATSAPP".equals(channel) ? factKey : factKey + ":" + channel;
    }

    /**
     * Only an ETA change needs judging: it is worth a message when the customer was already given an
     * estimate on this trip and the new one is at least the policy's threshold away from it. Without an
     * earlier promise there is nothing to correct - «Tu pedido salió» carries the first estimate.
     */
    private boolean worthTelling(CompanyScope scope, CustomerNotice notice, EnabledPolicy policy) {
        if (notice.type() != CustomerNoticeType.ETA_UPDATED) {
            return true;
        }
        if (notice.etaArrivalAt() == null || notice.tripId() == null) {
            return false;
        }
        Optional<OffsetDateTime> promised = outbox.lastPromisedEta(scope.companyId(), notice.orderId(), notice.tripId());
        int threshold = policy.etaThresholdMinutes() == null
                ? CustomerMessageTemplates.DEFAULT_ETA_THRESHOLD_MINUTES
                : policy.etaThresholdMinutes();
        return promised.isPresent() && movedEnough(promised.get(), notice.etaArrivalAt(), threshold);
    }

    static boolean movedEnough(OffsetDateTime promised, OffsetDateTime estimate, int thresholdMinutes) {
        return Duration.between(promised, estimate).abs().toMinutes() >= thresholdMinutes;
    }
}
