package com.ebim.tms.notification.application;

import com.ebim.tms.notification.application.port.DriverPushOutboxPort;
import com.ebim.tms.shared.notification.DriverPush;
import com.ebim.tms.shared.notification.DriverPushPublisher;
import com.ebim.tms.shared.security.CompanyScope;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The only implementation of {@link DriverPushPublisher} (V88, ADR-039): one {@code INSERT ... ON CONFLICT
 * DO NOTHING} into {@code tms.driver_push}, in the caller's transaction, inside a savepoint. Which phones,
 * and Firebase, are the worker's business after the commit.
 */
@Service
public class DriverPushRecorder implements DriverPushPublisher {

    private static final Logger log = LoggerFactory.getLogger(DriverPushRecorder.class);

    static final String QUEUED_METRIC = "tms.driver_push.queued";
    static final String QUEUE_FAILED_METRIC = "tms.driver_push.queue_failed";

    private final DriverPushOutboxPort outbox;
    private final MeterRegistry meterRegistry;

    public DriverPushRecorder(DriverPushOutboxPort outbox, MeterRegistry meterRegistry) {
        this.outbox = outbox;
        this.meterRegistry = meterRegistry;
    }

    @Override
    public void publish(CompanyScope scope, DriverPush push) {
        if (scope == null || push == null) {
            return;
        }
        try {
            boolean queued = outbox.inSavepoint(() -> outbox.insertIfAbsent(new DriverPushOutboxPort.NewPush(
                    scope.companyId(), push.carrierId(), push.tripId(), push.stopId(), push.type().name(),
                    push.title(), push.body(), push.dedupeKey(), push.occurredAt())));
            if (queued) {
                meterRegistry.counter(QUEUED_METRIC).increment();
            }
        } catch (RuntimeException failure) {
            // The by-product never takes the fact down with it. The savepoint already undid the insert.
            meterRegistry.counter(QUEUE_FAILED_METRIC).increment();
            log.warn("A driver push for trip {} of company {} could not be queued; the business change stands",
                    push.tripId(), scope.companyId(), failure);
        }
    }
}
