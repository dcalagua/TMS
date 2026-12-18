package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.TripException;
import com.ebim.tms.planning.domain.TripExceptionStatus;
import com.ebim.tms.planning.domain.TripExceptionType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where trip exceptions (incidents) are kept ({@code tms.trip_exception}). Implemented in {@code
 * infrastructure} over the JPA repository; the method names are the repository's on purpose, so the query
 * each one runs is obvious from the call site.
 */
public interface TripExceptionStorePort {

    /**
     * Open-problem counts for a whole page of trips in one grouped query - the board column that
     * says which shipment to open first. Trips with nothing open are absent from the result, so
     * callers default them to zero.
     */
    List<TripExceptionCount> countByStatusAndTripIds(UUID companyId, TripExceptionStatus status,
            Collection<UUID> tripIds);

    /**
     * How many problems of the day's trips are still open - the "is anybody sitting on something"
     * number. Rides {@code ix_trip_exception_company_open} (migration V27), which is partial on
     * OPEN precisely so this stays a small index scan as resolved history accumulates.
     */
    long countByStatusForDay(UUID companyId, TripExceptionStatus status, LocalDate date);

    /**
     * The problems raised against each operating day of a range, grouped by whether they are still
     * open - one statement behind the report's exception rate and the daily series.
     *
     * <p>Dated by the trip's planning date for the reason the day queries above give, stated once
     * more because it is the whole reason this is a join and not a range on {@code reportedAt}: an
     * exception carries the instant it was reported, and a problem reported at 00:40 on a shipment
     * that left yesterday evening is yesterday's problem.
     *
     * <p>Grouped by status rather than by type: the report's question is "how much went wrong, and
     * how much of it is still open", and a breakdown by {@code TripExceptionType} is a table
     * nobody asked for on a screen that already has two.
     */
    List<ExceptionDailyCount> countDailyByStatusForRange(UUID companyId, LocalDate from, LocalDate to);

    /**
     * The problems of one type still open on one trip - the set an incoming report is checked
     * against before it is allowed to become a row of its own.
     *
     * <p><b>Narrowed by type and not by stop, on purpose.</b> {@code trip_stop_id} is nullable, and
     * a derived query taking it as a parameter would compile to {@code trip_stop_id = null} for a
     * trip-level problem - which matches nothing in SQL, and would therefore switch the duplicate
     * check off for exactly the reports most likely to arrive twice. The stop is compared in memory
     * instead, by {@link TripException#restates}, over a result set that is one trip, one type and
     * still open: a handful of rows at the very worst.
     *
     * <p>Rides {@code ix_trip_exception_company_open} (migration V27), which is partial on OPEN so
     * this stays a small index scan as resolved history accumulates.
     */
    List<TripException> findByCompanyIdAndTripIdAndExceptionTypeAndStatus(UUID companyId, UUID tripId,
            TripExceptionType exceptionType, TripExceptionStatus status);

    /** Newest first: the most recent problem is the one a dispatcher is dealing with. */
    List<TripException> findByCompanyIdAndTripIdOrderByReportedAtDesc(UUID companyId, UUID tripId);

    Optional<TripException> findByIdAndCompanyId(UUID id, UUID companyId);

    /**
     * The same set as rows, newest first and capped by {@code limit} - the exceptions panel.
     * Newest first because a problem reported two minutes ago is the one nobody has looked at yet;
     * the count above tells the screen how many did not fit.
     */
    List<TripException> findByStatusForDay(UUID companyId, TripExceptionStatus status, LocalDate date,
            int limit);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    TripException saveAndFlush(TripException entity);

    // Spring Data projections: declared here so the application reads the rows without knowing the
    // repository; the repository returns them.

    interface TripExceptionCount {
        UUID getTripId();

        long getExceptionCount();
    }

    interface ExceptionDailyCount {
        LocalDate getPlanningDate();

        TripExceptionStatus getStatus();

        long getExceptionCount();
    }
}
