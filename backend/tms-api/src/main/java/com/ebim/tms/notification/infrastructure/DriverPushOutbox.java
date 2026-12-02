package com.ebim.tms.notification.infrastructure;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The statements of the driver push outbox (V88, ADR-039) - deliberately JDBC, for the reasons
 * {@link CustomerNotificationOutbox} gives: an {@code INSERT ... ON CONFLICT DO NOTHING} inside the
 * business transaction and its savepoint (no JPA flush of the caller's context), a {@code FOR UPDATE
 * SKIP LOCKED} claim with a lease, and per-row records.
 *
 * <p>The claim runs with no tenant bound, on the owner connection, so every statement names its rows
 * explicitly; the per-company work after it is bound to the company and RLS filters it again.
 */
@Repository
public class DriverPushOutbox {

    private final JdbcClient jdbc;
    private final DataSource dataSource;

    public DriverPushOutbox(JdbcClient jdbc, DataSource dataSource) {
        this.jdbc = jdbc;
        this.dataSource = dataSource;
    }

    /** A row to queue. */
    public record NewPush(UUID companyId, UUID carrierId, UUID tripId, UUID stopId, String eventType, String title,
            String body, String dedupeKey, OffsetDateTime occurredAt) {
    }

    /** @return true when a row was written, false when that fact was already queued */
    public boolean insertIfAbsent(NewPush push) {
        int inserted = jdbc.sql("""
                        INSERT INTO tms.driver_push (company_id, carrier_id, trip_id, stop_id, event_type, title, body,
                            status, dedupe_key, occurred_at, next_attempt_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, 'QUEUED', ?, ?, now())
                        ON CONFLICT (company_id, dedupe_key) DO NOTHING
                        """)
                .params(push.companyId(), push.carrierId(), push.tripId(), push.stopId(), push.eventType(),
                        push.title(), push.body(), push.dedupeKey(), push.occurredAt())
                .update();
        return inserted > 0;
    }

    /** One claimed row: which, and whose. */
    public record Claimed(UUID id, UUID companyId) {
    }

    /** Leases up to {@code limit} due rows until {@code leaseUntil}, oldest first. Its own transaction. */
    public List<Claimed> claimDue(OffsetDateTime now, OffsetDateTime leaseUntil, int limit) {
        return jdbc.sql("""
                        UPDATE tms.driver_push p
                           SET next_attempt_at = ?, updated_at = now()
                          FROM (SELECT id FROM tms.driver_push
                                 WHERE status = 'QUEUED' AND next_attempt_at <= ?
                                 ORDER BY next_attempt_at, id
                                 LIMIT ?
                                 FOR UPDATE SKIP LOCKED) due
                         WHERE p.id = due.id
                        RETURNING p.id, p.company_id
                        """)
                .params(leaseUntil, now, limit)
                .query((rs, row) -> new Claimed(rs.getObject("id", UUID.class), rs.getObject("company_id", UUID.class)))
                .list();
    }

    /** Pushes rows further out without touching anything else - a suspended or inactive tenant. */
    public void defer(Collection<UUID> ids, OffsetDateTime until) {
        if (ids.isEmpty()) {
            return;
        }
        jdbc.sql("UPDATE tms.driver_push SET next_attempt_at = :until, updated_at = now() "
                        + "WHERE status = 'QUEUED' AND id IN (:ids)")
                .param("until", until)
                .param("ids", List.copyOf(ids))
                .update();
    }

    /** A queued row, as the worker composes it. */
    public record QueuedPush(UUID id, UUID carrierId, UUID tripId, UUID stopId, String eventType, String title,
            String body, int attempts) {
    }

    public Optional<QueuedPush> findQueued(UUID companyId, UUID id) {
        return jdbc.sql("""
                        SELECT id, carrier_id, trip_id, stop_id, event_type, title, body, attempts
                          FROM tms.driver_push
                         WHERE company_id = ? AND id = ? AND status = 'QUEUED'
                        """)
                .params(companyId, id)
                .query((rs, row) -> new QueuedPush(rs.getObject("id", UUID.class),
                        rs.getObject("carrier_id", UUID.class), rs.getObject("trip_id", UUID.class),
                        rs.getObject("stop_id", UUID.class), rs.getString("event_type"), rs.getString("title"),
                        rs.getString("body"), rs.getInt("attempts")))
                .optional();
    }

    /** A live device to send to. The token leaves this class only towards the push port. */
    public record Target(UUID deviceId, String registrationToken) {

        @Override
        public String toString() {
            return "Target[deviceId=" + deviceId + "]";
        }
    }

    /**
     * The live devices of the users who can see the trip (ADR-044): the carrier's operators (a carrier
     * membership with no driver) and the user linked to the trip's assigned driver - never another driver
     * of the same carrier. The membership must still be active - a driver who left the carrier stops
     * ringing even if they never logged out. The trip's driver is read now, at send time, so a push queued
     * before a reassignment rings the driver who has the trip. Most recently seen first, capped.
     */
    public List<Target> liveDevices(UUID companyId, UUID carrierId, UUID tripId, int limit) {
        return jdbc.sql("""
                        SELECT d.id, d.registration_token
                          FROM tms.push_device d
                         WHERE d.company_id = ? AND d.carrier_id = ? AND d.revoked_at IS NULL
                           AND EXISTS (SELECT 1 FROM tms.membership m
                                         JOIN tms.app_user u ON u.id = m.app_user_id
                                        WHERE m.app_user_id = d.app_user_id AND m.company_id = d.company_id
                                          AND m.carrier_id = d.carrier_id AND m.active AND u.active
                                          AND (m.driver_id IS NULL
                                               OR m.driver_id = (SELECT t.driver_id FROM tms.trip t
                                                                  WHERE t.id = ? AND t.company_id = d.company_id)))
                         ORDER BY d.last_seen_at DESC, d.id
                         LIMIT ?
                        """)
                .params(companyId, carrierId, tripId, limit)
                .query((rs, row) -> new Target(rs.getObject("id", UUID.class), rs.getString("registration_token")))
                .list();
    }

    /** FCM said these tokens are dead: the devices are revoked, never deleted. */
    public int revokeUnregistered(UUID companyId, Collection<UUID> deviceIds, OffsetDateTime now) {
        if (deviceIds.isEmpty()) {
            return 0;
        }
        return jdbc.sql("UPDATE tms.push_device SET revoked_at = :now, revoke_reason = 'UNREGISTERED', "
                        + "updated_at = :now WHERE company_id = :companyId AND revoked_at IS NULL AND id IN (:ids)")
                .param("now", now).param("companyId", companyId).param("ids", List.copyOf(deviceIds))
                .update();
    }

    public void skip(UUID companyId, UUID id, String reason, OffsetDateTime now) {
        jdbc.sql("UPDATE tms.driver_push SET status = 'SKIPPED', skip_reason = ?, devices_targeted = 0, "
                        + "updated_at = ? WHERE company_id = ? AND id = ? AND status = 'QUEUED'")
                .params(reason, now, companyId, id)
                .update();
    }

    public void sent(UUID companyId, UUID id, String provider, int targeted, int reached, String lastError,
            OffsetDateTime now) {
        jdbc.sql("""
                        UPDATE tms.driver_push
                           SET status = 'SENT', provider = ?, devices_targeted = ?, devices_reached = ?,
                               attempts = attempts + 1, last_error = ?, sent_at = ?, updated_at = ?
                         WHERE company_id = ? AND id = ? AND status = 'QUEUED'
                        """)
                .params(provider, targeted, reached, abbreviate(lastError), now, now, companyId, id)
                .update();
    }

    /** One attempt failed: retried at {@code nextAttemptAt}, or FAILED when that is null. */
    public void attemptFailed(UUID companyId, UUID id, String provider, int targeted, String error,
            OffsetDateTime nextAttemptAt, OffsetDateTime now) {
        jdbc.sql("""
                        UPDATE tms.driver_push
                           SET status = CASE WHEN ?::timestamptz IS NULL THEN 'FAILED' ELSE 'QUEUED' END,
                               next_attempt_at = COALESCE(?::timestamptz, next_attempt_at),
                               provider = ?, devices_targeted = ?, devices_reached = 0,
                               attempts = attempts + 1, last_error = ?, updated_at = ?
                         WHERE company_id = ? AND id = ? AND status = 'QUEUED'
                        """)
                .params(nextAttemptAt, nextAttemptAt, provider, targeted, abbreviate(error), now, companyId, id)
                .update();
    }

    /**
     * Runs {@code work} inside a savepoint of the current transaction, rolling back to it on failure and
     * rethrowing - what makes "a push never fails the business change" true at the database level too.
     */
    public <T> T inSavepoint(Supplier<T> work) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            return work.get();
        }
        Connection connection = DataSourceUtils.getConnection(dataSource);
        Savepoint savepoint;
        try {
            savepoint = connection.setSavepoint();
        } catch (SQLException failure) {
            throw new DataAccessResourceFailureException("Could not set a savepoint", failure);
        }
        try {
            T result = work.get();
            connection.releaseSavepoint(savepoint);
            return result;
        } catch (RuntimeException failure) {
            try {
                connection.rollback(savepoint);
            } catch (SQLException rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            throw failure;
        } catch (SQLException releaseFailure) {
            throw new DataAccessResourceFailureException("Could not release a savepoint", releaseFailure);
        }
    }

    private static String abbreviate(String text) {
        if (text == null) {
            return null;
        }
        return text.length() <= 500 ? text : text.substring(0, 497) + "...";
    }
}
