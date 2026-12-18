package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.StopExecutionStatus;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.planning.domain.TripStop;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Where trips' stops are kept ({@code tms.trip_stop}). Implemented in {@code infrastructure} over the JPA
 * repository; the method names are the repository's on purpose, so the query each one runs is obvious from
 * the call site.
 */
public interface TripStopStorePort {

    /**
     * Stop counts for a whole board in one query. Trips with no stop yet are simply absent from
     * the result, so callers default them to zero.
     */
    List<TripStopCount> countByTripIds(Collection<UUID> tripIds);

    /**
     * How many stops of the day's running trips nobody has resolved yet - the denominator behind
     * "what is still outstanding out there".
     *
     * <p>Restricted to trips that are {@code tripStatus} ({@code IN_TRANSIT} in every caller):
     * a confirmed trip's stops are all PENDING and none of them is outstanding in any operational
     * sense, because the vehicle has not left. Backed by
     * {@code ix_trip_stop_company_unresolved} (migration V27).
     */
    long countOutstandingForDay(UUID companyId, LocalDate date, TripStatus tripStatus,
            Collection<StopExecutionStatus> outstanding);

    /**
     * The same set, narrowed to the stops whose service window has already closed - "which
     * deliveries are running late", counted rather than fetched.
     *
     * <p>{@code cutoff} is a {@link LocalTime} and not an instant, which is what makes this a
     * plain indexed comparison instead of a per-row time-zone conversion in SQL. It works because
     * every stop counted here belongs to the <em>same</em> planning date, so ordering by local
     * window time is ordering by absolute time: the caller resolves "what local time is it on that
     * date" once - now for today, end-of-day for a date already past, and no query at all for a
     * date still ahead - and passes the answer down. See {@code ControlTowerService.windowCutoff}.
     */
    long countOutstandingPastWindowForDay(UUID companyId, LocalDate date, TripStatus tripStatus,
            Collection<StopExecutionStatus> outstanding, LocalTime cutoff);

    /**
     * Every stop of a page of trips, in one query, ordered so a caller can group them as they
     * arrive - what turns "3 of 7 stops done" and "next stop, due 14:00" into a board column
     * instead of one lazy collection per row.
     *
     * <p>{@code JOIN FETCH s.trip} rather than a plain join: {@link TripStop#tripId()} reads
     * through the association, and a to-one fetch is the one kind that pages correctly in SQL.
     */
    List<TripStop> findByTripIds(Collection<UUID> tripIds);

    /**
     * Stops whose <em>estimated</em> arrival falls outside their window (V43, JOB 23).
     *
     * <p>Restricted to shipments that have not finished: an estimate about a stop already served is
     * a prediction about the past, and putting it on an operational panel would ask a supervisor to
     * act on something that has already happened one way or the other.
     *
     * <p>Deliberately NOT the same query as {@code findOutstandingForDay}. That one reports stops
     * that <b>have</b> run late; this reports stops predicted to. One is history and the other is
     * still actionable, and a panel that mixed them would be telling a supervisor to leave earlier
     * for a delivery that is already three hours old.
     */
    List<TripStop> findEtaMissingWindowForDay(UUID companyId, java.time.LocalDate date,
            java.util.Collection<TripStatus> activeStatuses,
            java.util.Collection<StopExecutionStatus> outstanding, int limit);

    /**
     * The outstanding stops of the day's running trips, most urgent first, capped by
     * {@code limit} - the "which stops are late" panel.
     *
     * <p>Ordered by the planned window end, which within one planning date is the same order as
     * the absolute instant it resolves to, so the most overdue stop is first and the panel's cap
     * throws away the least urgent rows rather than arbitrary ones. A stop with no window sorts
     * last (PostgreSQL orders nulls last on ASC), which is where it belongs: no window means it
     * cannot be late.
     */
    List<TripStop> findOutstandingForDay(UUID companyId, LocalDate date, TripStatus tripStatus,
            Collection<StopExecutionStatus> outstanding, int limit);

    StopServiceTotals serviceTotalsForRange(UUID companyId, LocalDate from, LocalDate to, String zone);

    // Spring Data projections: declared here so the application reads the rows without knowing the
    // repository; the repository returns them.

    interface TripStopCount {
        UUID getTripId();

        long getStopCount();
    }

    /** The projection behind {@link #serviceTotalsForRange}; its aliases are quoted to keep their case. */
    interface StopServiceTotals {
        long getStops();

        long getStopsCompleted();

        long getStopsSkipped();

        long getStopsFailed();

        long getWindowsMeasured();

        long getWindowsMissed();
    }
}
