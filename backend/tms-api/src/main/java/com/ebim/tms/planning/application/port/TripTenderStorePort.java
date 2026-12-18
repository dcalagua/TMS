package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.TenderStatus;
import com.ebim.tms.planning.domain.TripTender;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where trip tenders to carriers are kept ({@code tms.trip_tender}). Implemented in {@code infrastructure}
 * over the JPA repository; the method names are the repository's on purpose, so the query each one runs is
 * obvious from the call site.
 */
public interface TripTenderStorePort {

    /**
     * Every tender attempt made on the range's shipments, grouped by state - the acceptance and
     * rejection figures, in one statement.
     *
     * <p>Counts <em>attempts</em> and not shipments, which is the only honest denominator: a
     * shipment refused by two carriers and taken by a third is three attempts and one shipment, and
     * an acceptance rate over shipments would report it as 100%.
     *
     * <p>Dated by the trip's planning date rather than by {@code sentAt}, so a tender placed on
     * Friday for Monday's shipment is counted against Monday - the day the rest of the report is
     * about.
     *
     * <p><b>The stored state, not the effective one.</b> A {@code SENT} offer whose deadline has
     * passed and which nothing has resolved yet is counted as {@code SENT}, because that is what
     * the row says; expiry is applied when the tender is next touched, for the reason migration
     * V31 section 1b gives. The consequence is bounded and stated rather than papered over with a
     * {@code now()} inside the query: yesterday's unanswered offers can sit in {@code SENT} for a
     * while, so {@code EXPIRED} is a floor on how many lapsed and the acceptance rate - taken over
     * answered attempts only - is unaffected either way.
     */
    List<TenderStatusCount> countByStatusForRange(UUID companyId, LocalDate from, LocalDate to);

    /**
     * What one carrier has been offered and not yet answered - the carrier's own inbox, read by the
     * M2M endpoint.
     *
     * <p>Returns tenders that have lapsed as well, deliberately: the caller filters on
     * {@code awaitsResponseAt} so that "expired" is decided by one rule in one place rather than by
     * a {@code now()} inside a query that a test could not control.
     */
    List<TripTender> findByCompanyIdAndCarrierIdAndStatusOrderBySentAtAsc(UUID companyId, UUID carrierId,
            TenderStatus status);

    /**
     * The accepted attempt, if there is one - at most one exists, ever
     * ({@code uq_trip_tender_accepted}).
     */
    Optional<TripTender> findByCompanyIdAndTripIdAndStatus(UUID companyId, UUID tripId, TenderStatus status);

    /** One trip's attempts, newest first - the order the workspace renders them in. */
    List<TripTender> findByCompanyIdAndTripIdOrderByAttemptDesc(UUID companyId, UUID tripId);

    Optional<TripTender> findByIdAndCompanyId(UUID id, UUID companyId);

    /**
     * The trip's live attempt, if it has one - at most one exists ({@code uq_trip_tender_live}).
     *
     * <p>"Live" here is the stored sense: a sent tender past its deadline is still returned, because
     * this is what {@code TripTenderService} calls in order to <em>resolve</em> that lapse. A caller
     * that wants "can the carrier still answer" asks {@code TripTender.awaitsResponseAt}.
     */
    Optional<TripTender> findLive(UUID companyId, UUID tripId);

    /** The highest attempt number used on this trip, or 0 - what the next attempt counts from. */
    int maxAttempt(UUID tripId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    TripTender saveAndFlush(TripTender entity);

    // Spring Data projections: declared here so the application reads the rows without knowing the
    // repository; the repository returns them.

    interface TenderStatusCount {
        TenderStatus getStatus();

        long getTenderCount();
    }
}
