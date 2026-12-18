package com.ebim.tms.notification.application;

import com.ebim.tms.notification.application.port.DriverPushOutboxPort;
import com.ebim.tms.notification.application.port.DriverPushOutboxPort.QueuedPush;
import com.ebim.tms.notification.application.port.DriverPushOutboxPort.Target;
import com.ebim.tms.notification.application.port.PushNotificationPort.PushMessage;
import com.ebim.tms.notification.application.port.PushNotificationPort.PushResult;
import com.ebim.tms.shared.security.CompanyScope;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The database half of the driver push worker (V88, ADR-039): claim, compose, record. Its own bean so
 * {@code @Transactional} works through the proxy, with the three-phase shape of
 * {@link CustomerNotificationQueue}: no transaction spans a call to Firebase.
 *
 * <p>{@link #claim} runs with no tenant bound; {@link #prepare} and {@link #record} under the company's
 * {@code SystemJobAuthentication}, so RLS filters every read again (ADR-005).
 */
@Service
public class DriverPushQueue {

    public static final String NO_DEVICE = "NO_DEVICE";

    static final String SENT_METRIC = "tms.driver_push.sent";
    static final String FAILED_METRIC = "tms.driver_push.failed";
    static final String DEVICE_REVOKED_METRIC = "tms.driver_push.device_revoked";

    private final DriverPushOutboxPort outbox;
    private final PushProperties properties;
    private final MeterRegistry meterRegistry;
    private final Clock clock;

    public DriverPushQueue(DriverPushOutboxPort outbox, PushProperties properties, MeterRegistry meterRegistry,
            Clock clock) {
        this.outbox = outbox;
        this.properties = properties;
        this.meterRegistry = meterRegistry;
        this.clock = clock;
    }

    /** Phase one: lease what is due, across every company, and commit before anything is sent. */
    @Transactional
    public List<DriverPushOutboxPort.Claimed> claim() {
        OffsetDateTime now = now();
        OffsetDateTime leaseUntil = now.plus(properties.requestTimeout().multipliedBy(4)).plusMinutes(1);
        return outbox.claimDue(now, leaseUntil, properties.batchSize());
    }

    @Transactional
    public void defer(Collection<UUID> ids, Duration by) {
        outbox.defer(ids, now().plus(by));
    }

    /** A push ready to leave, and the devices it goes to. The tokens are never logged. */
    public record Prepared(UUID id, PushMessage message, List<Target> targets, int attempts) {

        @Override
        public String toString() {
            return "Prepared[id=" + id + ", devices=" + targets.size() + "]";
        }
    }

    /**
     * Phase two (first half): the carrier's live devices, now - a phone registered after the fact still
     * rings, one logged out does not. A push with nobody to ring is SKIPPED here.
     */
    @Transactional
    public Optional<Prepared> prepare(CompanyScope scope, UUID id) {
        Optional<QueuedPush> found = outbox.findQueued(scope.companyId(), id);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        QueuedPush push = found.get();
        List<Target> targets = outbox.liveDevices(scope.companyId(), push.carrierId(), push.tripId(),
                properties.maxDevicesPerPush());
        if (targets.isEmpty()) {
            outbox.skip(scope.companyId(), id, NO_DEVICE, now());
            return Optional.empty();
        }
        Map<String, String> data = new LinkedHashMap<>();
        data.put("type", push.eventType());
        data.put("tripId", push.tripId().toString());
        if (push.stopId() != null) {
            data.put("stopId", push.stopId().toString());
        }
        data.put("pushId", push.id().toString());
        String collapseKey = push.eventType().toLowerCase(java.util.Locale.ROOT) + "-" + push.tripId();
        return Optional.of(new Prepared(id, new PushMessage(push.title(), push.body(), data, collapseKey), targets,
                push.attempts()));
    }

    /** What each device's send said, collected by the dispatcher outside any transaction. */
    public record DeviceOutcome(UUID deviceId, PushResult result) {
    }

    /**
     * Phase three: what the provider said for every device. Reached at least one phone: SENT. None, and
     * some failure worth another try: QUEUED again with backoff. Otherwise FAILED. Dead tokens revoke
     * their devices whatever the rest said. {@code REQUIRES_NEW} and one call per push.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(CompanyScope scope, UUID id, String provider, List<DeviceOutcome> outcomes, int attemptsMade) {
        OffsetDateTime now = now();
        List<UUID> dead = new ArrayList<>();
        int reached = 0;
        boolean retryable = false;
        String lastError = null;
        for (DeviceOutcome outcome : outcomes) {
            switch (outcome.result().outcome()) {
                case SENT -> reached++;
                case INVALID_TOKEN -> {
                    dead.add(outcome.deviceId());
                    lastError = outcome.result().error();
                }
                case RETRYABLE -> {
                    retryable = true;
                    lastError = outcome.result().error();
                }
                case PERMANENT -> lastError = outcome.result().error();
            }
        }
        int revoked = outbox.revokeUnregistered(scope.companyId(), dead, now);
        if (revoked > 0) {
            meterRegistry.counter(DEVICE_REVOKED_METRIC).increment(revoked);
        }
        if (reached > 0) {
            outbox.sent(scope.companyId(), id, provider, outcomes.size(), reached, lastError, now);
            meterRegistry.counter(SENT_METRIC).increment();
            return;
        }
        Optional<OffsetDateTime> next = retryable ? nextAttemptAt(attemptsMade + 1, now) : Optional.empty();
        outbox.attemptFailed(scope.companyId(), id, provider, outcomes.size(), lastError, next.orElse(null), now);
        if (next.isEmpty()) {
            meterRegistry.counter(FAILED_METRIC).increment();
        }
    }

    Optional<OffsetDateTime> nextAttemptAt(int attemptsMade, OffsetDateTime now) {
        return CustomerNotificationQueue.backoff(attemptsMade, properties.maxAttempts(), properties.retryBaseDelay(),
                properties.retryMaxDelay()).map(now::plus);
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
