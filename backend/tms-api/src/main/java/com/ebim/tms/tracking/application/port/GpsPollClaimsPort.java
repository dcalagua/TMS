package com.ebim.tms.tracking.application.port;

import com.ebim.tms.tracking.domain.GpsPollStatus;
import com.ebim.tms.tracking.domain.GpsProvider;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * The lease that lets several instances poll GPS vendors without polling one account twice (ADR-007
 * addendum): due connections are claimed with {@code SKIP LOCKED} across tenants, and each poll's
 * outcome releases its claim. Implemented in {@code infrastructure} with plain JDBC.
 */
public interface GpsPollClaimsPort {

    /** A claimed connection: enough to load its company scope and then the row itself. */
    record Claim(UUID connectionId, UUID companyId, GpsProvider provider) {
    }

    /** How a poll ended, for the circuit breaker: a success resets it, a failure counts, a skip neither. */
    enum Verdict { SUCCESS, FAILURE, NEUTRAL }

    /** Claims up to {@code batchSize} due connections for {@code lease}, and schedules their next poll. */
    List<Claim> claimDue(int batchSize, Duration lease);

    /**
     * Writes one poll's outcome and releases the lease. {@code nextPollAt} overrides the claim's
     * schedule (a rate-limited account waits longer); null keeps it. {@code cursor} null keeps it.
     */
    @SuppressWarnings("java:S107")
    void complete(Claim claim, OffsetDateTime at, GpsPollStatus status, String error, Integer positions,
            Verdict verdict, int failuresToOpen, OffsetDateTime circuitUntil, OffsetDateTime nextPollAt,
            OffsetDateTime cursor);
}
