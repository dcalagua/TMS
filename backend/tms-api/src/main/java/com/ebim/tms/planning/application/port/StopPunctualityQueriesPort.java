package com.ebim.tms.planning.application.port;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** The served and open stops delay-risk learns from (ADR-036). Implemented in {@code infrastructure} over JDBC. */
public interface StopPunctualityQueriesPort {

    /**
     * One stop of a trip, with the departure that precedes it: the previous stop's, or the trip's own
     * for the first stop - planned (the stamped ADR-011 schedule) and actual.
     */
    record StopRow(UUID tripId, String shipmentNumber, String tripStatus, LocalDate planningDate,
            UUID routeId, UUID vehicleId, UUID carrierId, UUID stopId, int sequence, UUID destinationId,
            String executionStatus, LocalTime windowStart, LocalTime windowEnd, OffsetDateTime etaArrivalAt,
            OffsetDateTime etaDepartureAt, OffsetDateTime actualArrivalAt, OffsetDateTime actualDepartureAt,
            OffsetDateTime previousPlannedDepartureAt, OffsetDateTime previousActualDepartureAt,
            OffsetDateTime tripPlannedDepartureAt, OffsetDateTime tripActualDepartureAt, int incidents) {
    }

    /**
     * Cross-tenant, for the scheduled fit only (ADR-036 section 4): which companies ran trips since
     * {@code since}. Runs on the owner connection of a scheduled thread, like
     * {@link LiveFleetQueries#companiesWithTripsOnRoad}; the fit itself then runs bound to each
     * company.
     */
    List<UUID> companiesWithTripsRunSince(LocalDate since);

    /** The stops of the day's trips still ahead (and of every trip on the road when asked), at most {@code limit}. */
    List<StopRow> open(UUID companyId, LocalDate date, boolean includeOnRoad, int limit);

    /** Served stops of trips planned between {@code from} and {@code to}, newest days first, at most {@code limit}. */
    List<StopRow> served(UUID companyId, LocalDate from, LocalDate to, int limit);
}
