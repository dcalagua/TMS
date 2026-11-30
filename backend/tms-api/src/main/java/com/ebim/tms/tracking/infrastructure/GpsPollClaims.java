package com.ebim.tms.tracking.infrastructure;

import com.ebim.tms.tracking.domain.GpsProvider;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The poller's two statements against {@code tms.gps_provider_connection} (V85), in plain SQL because
 * neither is expressible in JPA: a claim with {@code FOR UPDATE SKIP LOCKED ... RETURNING}, and a
 * result write that must not trip over an administrator's concurrent edit.
 *
 * <p>Both run on the owner connection, with no company scope - the poller serves every tenant, so
 * {@code TenantScopedDataSource} leaves it outside RLS - and both therefore carry their own predicates:
 * the claim filters by due-ness only and returns each row's company, and the result write names the
 * row by id <em>and</em> company.
 *
 * <h2>Why two instances never poll one account twice</h2>
 *
 * <p>The claim is one statement: it locks the due rows it can ({@code SKIP LOCKED}: rows another
 * instance is claiming at that instant are skipped, not waited for), advances {@code next_poll_at} by
 * the row's own interval and sets a lease, then commits. After that the row is not due for anybody
 * until the interval has passed, and the lease keeps it from being claimed again even if the
 * interval is shorter than one slow poll. A node that dies mid-poll loses its lease after
 * {@code tms.gps.polling.lease}; nothing else needs cleaning up.
 */
@Component
public class GpsPollClaims {

    private final JdbcTemplate jdbc;

    public GpsPollClaims(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** A claimed connection: enough to load its company scope and then the row itself. */
    public record Claim(UUID connectionId, UUID companyId, GpsProvider provider) {
    }

    /** How a poll ended, for the circuit breaker: a success resets it, a failure counts, a skip neither. */
    public enum Verdict { SUCCESS, FAILURE, NEUTRAL }

    public List<Claim> claimDue(int batchSize, Duration lease) {
        return jdbc.query("""
                UPDATE tms.gps_provider_connection c
                   SET poll_lease_until = now() + make_interval(secs => ?),
                       next_poll_at = now() + make_interval(secs => c.poll_interval_seconds)
                 WHERE c.id IN (
                       SELECT d.id
                         FROM tms.gps_provider_connection d
                        WHERE d.enabled
                          AND d.provider <> 'GENERIC_WEBHOOK'
                          AND d.credential_ciphertext IS NOT NULL
                          AND (d.next_poll_at IS NULL OR d.next_poll_at <= now())
                          AND (d.poll_lease_until IS NULL OR d.poll_lease_until <= now())
                          AND (d.circuit_open_until IS NULL OR d.circuit_open_until <= now())
                        ORDER BY d.next_poll_at NULLS FIRST
                        LIMIT ?
                          FOR UPDATE SKIP LOCKED)
                RETURNING c.id, c.company_id, c.provider
                """,
                (row, index) -> new Claim(row.getObject("id", UUID.class), row.getObject("company_id", UUID.class),
                        GpsProvider.valueOf(row.getString("provider"))),
                (double) lease.toSeconds(), batchSize);
    }

    /**
     * Writes one poll's outcome and releases the lease. {@code nextPollAt} overrides the claim's
     * schedule (a rate-limited account waits longer); null keeps it. {@code cursor} null keeps it.
     */
    @SuppressWarnings("java:S107")
    public void complete(Claim claim, OffsetDateTime at, String status, String error, Integer positions,
            Verdict verdict, int failuresToOpen, OffsetDateTime circuitUntil, OffsetDateTime nextPollAt,
            OffsetDateTime cursor) {
        boolean failure = verdict == Verdict.FAILURE;
        boolean success = verdict == Verdict.SUCCESS;
        jdbc.update("""
                UPDATE tms.gps_provider_connection
                   SET last_poll_at = ?,
                       last_poll_status = ?,
                       last_poll_error = ?,
                       last_poll_positions = ?,
                       consecutive_failures = CASE WHEN ? THEN consecutive_failures + 1
                                                   WHEN ? THEN 0 ELSE consecutive_failures END,
                       circuit_open_until = CASE WHEN ? AND consecutive_failures + 1 >= ? THEN ?
                                                 WHEN ? THEN NULL ELSE circuit_open_until END,
                       next_poll_at = COALESCE(?, next_poll_at),
                       poll_cursor = COALESCE(?, poll_cursor),
                       poll_lease_until = NULL
                 WHERE id = ? AND company_id = ?
                """,
                ts(at), status, abbreviate(error), positions,
                failure, success,
                failure, failuresToOpen, ts(circuitUntil), success,
                ts(nextPollAt), ts(cursor),
                claim.connectionId(), claim.companyId());
    }

    private static Timestamp ts(OffsetDateTime value) {
        return value == null ? null : Timestamp.from(value.toInstant());
    }

    private static String abbreviate(String error) {
        return error == null ? null : error.length() > 500 ? error.substring(0, 500) : error;
    }
}
