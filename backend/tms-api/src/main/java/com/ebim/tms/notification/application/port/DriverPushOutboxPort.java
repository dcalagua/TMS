package com.ebim.tms.notification.application.port;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The driver-push outbox ({@code tms.driver_push}, ADR-039) and the devices it is sent to: what the
 * business transaction queues, what the dispatcher claims and how each attempt ends. Implemented in
 * {@code infrastructure} over JDBC.
 */
public interface DriverPushOutboxPort {

    /** A row to queue. */
    record NewPush(UUID companyId, UUID carrierId, UUID tripId, UUID stopId, String eventType, String title,
            String body, String dedupeKey, OffsetDateTime occurredAt) {
    }

    /** One claimed row: which, and whose. */
    record Claimed(UUID id, UUID companyId) {
    }

    /** A queued row, as the worker composes it. */
    record QueuedPush(UUID id, UUID carrierId, UUID tripId, UUID stopId, String eventType, String title,
            String body, int attempts) {
    }

    /** A live device to send to. The token leaves this class only towards the push port. */
    record Target(UUID deviceId, String registrationToken) {

        @Override
        public String toString() {
            return "Target[deviceId=" + deviceId + "]";
        }
    }

    /** @return true when a row was written, false when that fact was already queued */
    boolean insertIfAbsent(NewPush push);

    /** Leases up to {@code limit} due rows until {@code leaseUntil}, oldest first. Its own transaction. */
    List<Claimed> claimDue(OffsetDateTime now, OffsetDateTime leaseUntil, int limit);

    /** Pushes rows further out without touching anything else - a suspended or inactive tenant. */
    void defer(Collection<UUID> ids, OffsetDateTime until);

    Optional<QueuedPush> findQueued(UUID companyId, UUID id);

    /**
     * The live devices of the users who can see the trip (ADR-044): the carrier's operators (a carrier
     * membership with no driver) and the user linked to the trip's assigned driver - never another driver
     * of the same carrier. The membership must still be active - a driver who left the carrier stops
     * ringing even if they never logged out. The trip's driver is read now, at send time, so a push queued
     * before a reassignment rings the driver who has the trip. Most recently seen first, capped.
     */
    List<Target> liveDevices(UUID companyId, UUID carrierId, UUID tripId, int limit);

    /** FCM said these tokens are dead: the devices are revoked, never deleted. */
    int revokeUnregistered(UUID companyId, Collection<UUID> deviceIds, OffsetDateTime now);

    void skip(UUID companyId, UUID id, String reason, OffsetDateTime now);

    void sent(UUID companyId, UUID id, String provider, int targeted, int reached, String lastError,
            OffsetDateTime now);

    /** One attempt failed: retried at {@code nextAttemptAt}, or FAILED when that is null. */
    void attemptFailed(UUID companyId, UUID id, String provider, int targeted, String error,
            OffsetDateTime nextAttemptAt, OffsetDateTime now);

    /**
     * Runs {@code work} inside a savepoint of the current transaction, rolling back to it on failure and
     * rethrowing - what makes "a push never fails the business change" true at the database level too.
     */
    <T> T inSavepoint(Supplier<T> work);
}
