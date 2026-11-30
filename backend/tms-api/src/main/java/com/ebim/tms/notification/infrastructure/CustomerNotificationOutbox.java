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
 * The statements of the customer notification outbox (V80, ADR-032) that are deliberately not JPA:
 *
 * <ul>
 *   <li>{@link #insertIfAbsent} - one {@code INSERT ... ON CONFLICT DO NOTHING}, run inside the business
 *       transaction, so a retried dispatch queues once and a duplicate never surfaces as an error;</li>
 *   <li>{@link #claimDue} - {@code FOR UPDATE SKIP LOCKED} with a lease, so several instances drain one
 *       queue without a leader (the webhook dispatcher's shape, V35);</li>
 *   <li>{@link #inSavepoint} - the guard that keeps a failure here from aborting the business transaction
 *       it runs in (PostgreSQL aborts the whole transaction on any failed statement otherwise).</li>
 * </ul>
 *
 * <p>The claim runs with no tenant bound - on the owner connection, like the webhook dispatcher - so every
 * statement here names its rows explicitly; the per-company work after it is bound to the company.
 */
@Repository
public class CustomerNotificationOutbox {

    private final JdbcClient jdbc;
    private final DataSource dataSource;

    public CustomerNotificationOutbox(JdbcClient jdbc, DataSource dataSource) {
        this.jdbc = jdbc;
        this.dataSource = dataSource;
    }

    /**
     * What the business transaction needs of a policy that is on. {@code channels} is every channel of the
     * policy (V86), first one first; {@code channel} is that first one.
     */
    public record EnabledPolicy(String eventType, String channel, boolean includeTrackingLink,
            Integer etaThresholdMinutes, List<String> channels) {

        public EnabledPolicy {
            channels = channels == null || channels.isEmpty() ? List.of(channel) : List.copyOf(channels);
        }

        public EnabledPolicy(String eventType, String channel, boolean includeTrackingLink,
                Integer etaThresholdMinutes) {
            this(eventType, channel, includeTrackingLink, etaThresholdMinutes, null);
        }
    }

    /**
     * The company's policies that are switched on. JDBC rather than JPA on purpose: this runs inside the
     * caller's persistence context and savepoint, and a JPA query would flush that context's pending
     * business changes into the savepoint - where a rollback of this by-product would silently undo them.
     */
    public List<EnabledPolicy> enabledPolicies(UUID companyId) {
        return jdbc.sql("""
                        SELECT event_type, channel, channels, include_tracking_link, eta_threshold_minutes
                          FROM tms.customer_notification_policy
                         WHERE company_id = ? AND enabled
                        """)
                .params(companyId)
                .query((rs, row) -> new EnabledPolicy(rs.getString("event_type"), rs.getString("channel"),
                        rs.getBoolean("include_tracking_link"), (Integer) rs.getObject("eta_threshold_minutes"),
                        channelsOf(rs.getArray("channels"))))
                .list();
    }

    private static List<String> channelsOf(java.sql.Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        Object values = array.getArray();
        return values instanceof String[] strings ? List.of(strings) : List.of();
    }

    /** A row to queue. Everything but the composition, which the worker does. */
    public record NewMessage(UUID companyId, UUID orderId, UUID tripId, UUID stopId, String eventType, String channel,
            boolean includeTrackingLink, OffsetDateTime etaAt, OffsetDateTime windowFrom, OffsetDateTime windowTo,
            UUID carrierId, UUID vehicleId, String dedupeKey, OffsetDateTime occurredAt) {
    }

    /** @return true when a row was written, false when that fact was already queued */
    public boolean insertIfAbsent(NewMessage message) {
        int inserted = jdbc.sql("""
                        INSERT INTO tms.customer_notification (
                            id, company_id, order_id, trip_id, stop_id, event_type, channel, status,
                            include_tracking_link, eta_at, window_from, window_to, carrier_id, vehicle_id,
                            dedupe_key, occurred_at, next_attempt_at)
                        VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, ?, 'QUEUED', ?, ?, ?, ?, ?, ?, ?, ?, now())
                        ON CONFLICT (company_id, dedupe_key) DO NOTHING
                        """)
                .params(message.companyId(), message.orderId(), message.tripId(), message.stopId(),
                        message.eventType(), message.channel(), message.includeTrackingLink(), message.etaAt(),
                        message.windowFrom(), message.windowTo(), message.carrierId(), message.vehicleId(),
                        message.dedupeKey(), message.occurredAt())
                .update();
        return inserted > 0;
    }

    /**
     * The estimate the customer was last given for this order on this trip - by «Tu pedido salió» or a
     * previous «Nueva hora estimada» that was not skipped - or empty when none was ever given.
     */
    public Optional<OffsetDateTime> lastPromisedEta(UUID companyId, UUID orderId, UUID tripId) {
        return jdbc.sql("""
                        SELECT eta_at FROM tms.customer_notification
                         WHERE company_id = ? AND order_id = ? AND trip_id = ?
                           AND event_type IN ('TRIP_DISPATCHED', 'ETA_UPDATED')
                           AND status <> 'SKIPPED' AND eta_at IS NOT NULL
                         ORDER BY created_at DESC, id DESC
                         LIMIT 1
                        """)
                .params(companyId, orderId, tripId)
                .query(OffsetDateTime.class)
                .optional();
    }

    /** One claimed row: which, and whose. */
    public record Claimed(UUID id, UUID companyId) {
    }

    /**
     * Leases up to {@code limit} due rows until {@code leaseUntil} and returns them, oldest first. Must run
     * in a transaction of its own that commits before anything is sent.
     */
    public List<Claimed> claimDue(OffsetDateTime now, OffsetDateTime leaseUntil, int limit) {
        return jdbc.sql("""
                        UPDATE tms.customer_notification n
                           SET next_attempt_at = ?, updated_at = now()
                          FROM (SELECT id FROM tms.customer_notification
                                 WHERE status = 'QUEUED' AND next_attempt_at <= ?
                                 ORDER BY next_attempt_at, id
                                 LIMIT ?
                                 FOR UPDATE SKIP LOCKED) due
                         WHERE n.id = due.id
                        RETURNING n.id, n.company_id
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
        jdbc.sql("UPDATE tms.customer_notification SET next_attempt_at = :until, updated_at = now() "
                        + "WHERE status = 'QUEUED' AND id IN (:ids)")
                .param("until", until)
                .param("ids", List.copyOf(ids))
                .update();
    }

    /**
     * Runs {@code work} inside a savepoint of the current transaction, rolling back to it on failure and
     * rethrowing. Outside a transaction it simply runs. This is what makes "a customer notice never fails
     * the business change" true at the database level, not only in Java.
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
}
