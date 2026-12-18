package com.ebim.tms.orders.infrastructure;

import com.ebim.tms.orders.application.port.TrackingWidgetLockoutStorePort;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The per-order brute-force brake of the tracking widget (V86, {@code tms.tracking_widget_lockout}).
 *
 * <p>Runs in the lookup's transaction, as {@code tms_app} bound to the widget's company, so RLS filters
 * every statement here too. A miss is one atomic upsert: concurrent wrong guesses from many addresses
 * cannot race past the limit.
 */
@Repository
public class TrackingWidgetLockoutStore implements TrackingWidgetLockoutStorePort {

    private final JdbcClient jdbc;

    public TrackingWidgetLockoutStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Until when the order refuses every widget lookup, if it is locked right now. */
    @Override
    public Optional<OffsetDateTime> lockedUntil(UUID companyId, UUID orderId, OffsetDateTime now) {
        return jdbc.sql("""
                        SELECT locked_until FROM tms.tracking_widget_lockout
                         WHERE company_id = :companyId AND order_id = :orderId AND locked_until > :now
                        """)
                .param("companyId", companyId)
                .param("orderId", orderId)
                .param("now", now)
                .query(OffsetDateTime.class)
                .optional();
    }

    /**
     * Counts one wrong value for the order. The count restarts when the current window is older than
     * {@code window}; reaching {@code maxMisses} inside it locks the order for {@code lockFor}.
     *
     * @return the misses now counted in the window
     */
    @Override
    public int recordMiss(UUID companyId, UUID orderId, OffsetDateTime now, Duration window, int maxMisses,
            Duration lockFor) {
        return jdbc.sql("""
                        INSERT INTO tms.tracking_widget_lockout AS l
                               (order_id, company_id, misses, window_started_at, locked_until, updated_at)
                        VALUES (:orderId, :companyId, 1, :now,
                                CASE WHEN 1 >= :maxMisses THEN CAST(:lockedUntil AS timestamptz) END, :now)
                        ON CONFLICT (order_id) DO UPDATE SET
                            misses = CASE WHEN l.window_started_at <= :windowStart THEN 1 ELSE l.misses + 1 END,
                            window_started_at = CASE WHEN l.window_started_at <= :windowStart THEN :now
                                                     ELSE l.window_started_at END,
                            locked_until = CASE
                                WHEN (CASE WHEN l.window_started_at <= :windowStart THEN 1 ELSE l.misses + 1 END)
                                     >= :maxMisses THEN CAST(:lockedUntil AS timestamptz)
                                ELSE l.locked_until END,
                            updated_at = :now
                        RETURNING misses
                        """)
                .param("orderId", orderId)
                .param("companyId", companyId)
                .param("now", now)
                .param("windowStart", now.minus(window))
                .param("maxMisses", maxMisses)
                .param("lockedUntil", now.plus(lockFor))
                .query(Integer.class)
                .single();
    }

    /** A right answer clears the count (but never a lock: a locked order is not even checked). */
    @Override
    public void reset(UUID companyId, UUID orderId, OffsetDateTime now) {
        jdbc.sql("""
                        UPDATE tms.tracking_widget_lockout
                           SET misses = 0, updated_at = :now
                         WHERE company_id = :companyId AND order_id = :orderId AND misses > 0
                        """)
                .param("companyId", companyId)
                .param("orderId", orderId)
                .param("now", now)
                .update();
    }
}
