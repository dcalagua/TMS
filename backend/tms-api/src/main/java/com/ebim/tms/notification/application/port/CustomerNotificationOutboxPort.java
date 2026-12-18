package com.ebim.tms.notification.application.port;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The customer-notification outbox ({@code tms.customer_notification}, V80): what the business
 * transaction queues and what the dispatcher claims. Implemented in {@code infrastructure} over JDBC.
 */
public interface CustomerNotificationOutboxPort {

    /**
     * What the business transaction needs of a policy that is on. {@code channels} is every channel of the
     * policy (V86), first one first; {@code channel} is that first one.
     */
    record EnabledPolicy(String eventType, String channel, boolean includeTrackingLink,
            Integer etaThresholdMinutes, List<String> channels) {

        public EnabledPolicy {
            channels = channels == null || channels.isEmpty() ? List.of(channel) : List.copyOf(channels);
        }

        public EnabledPolicy(String eventType, String channel, boolean includeTrackingLink,
                Integer etaThresholdMinutes) {
            this(eventType, channel, includeTrackingLink, etaThresholdMinutes, null);
        }
    }

    /** A row to queue. Everything but the composition, which the worker does. */
    record NewMessage(UUID companyId, UUID orderId, UUID tripId, UUID stopId, String eventType, String channel,
            boolean includeTrackingLink, OffsetDateTime etaAt, OffsetDateTime windowFrom, OffsetDateTime windowTo,
            UUID carrierId, UUID vehicleId, String dedupeKey, OffsetDateTime occurredAt) {
    }

    /** One claimed row: which, and whose. */
    record Claimed(UUID id, UUID companyId) {
    }

    /**
     * The company's policies that are switched on. JDBC rather than JPA on purpose: this runs inside the
     * caller's persistence context and savepoint, and a JPA query would flush that context's pending
     * business changes into the savepoint - where a rollback of this by-product would silently undo them.
     */
    List<EnabledPolicy> enabledPolicies(UUID companyId);

    /** @return true when a row was written, false when that fact was already queued */
    boolean insertIfAbsent(NewMessage message);

    /**
     * The estimate the customer was last given for this order on this trip - by «Tu pedido salió» or a
     * previous «Nueva hora estimada» that was not skipped - or empty when none was ever given.
     */
    Optional<OffsetDateTime> lastPromisedEta(UUID companyId, UUID orderId, UUID tripId);

    /**
     * Leases up to {@code limit} due rows until {@code leaseUntil} and returns them, oldest first. Must run
     * in a transaction of its own that commits before anything is sent.
     */
    List<Claimed> claimDue(OffsetDateTime now, OffsetDateTime leaseUntil, int limit);

    /** Pushes rows further out without touching anything else - a suspended or inactive tenant. */
    void defer(Collection<UUID> ids, OffsetDateTime until);

    /**
     * Runs {@code work} inside a savepoint of the current transaction, rolling back to it on failure and
     * rethrowing. Outside a transaction it simply runs. This is what makes "a customer notice never fails
     * the business change" true at the database level, not only in Java.
     */
    <T> T inSavepoint(Supplier<T> work);
}
