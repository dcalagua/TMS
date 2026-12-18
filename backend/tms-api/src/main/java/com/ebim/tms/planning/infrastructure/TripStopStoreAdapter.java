package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.port.TripStopStorePort;
import com.ebim.tms.planning.domain.StopExecutionStatus;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.planning.domain.TripStop;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/** {@link TripStopStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class TripStopStoreAdapter implements TripStopStorePort {

    private final TripStopRepository stops;

    public TripStopStoreAdapter(TripStopRepository stops) {
        this.stops = stops;
    }

    @Override
    public List<TripStopCount> countByTripIds(Collection<UUID> tripIds) {
        return stops.countByTripIds(tripIds);
    }

    @Override
    public long countOutstandingForDay(UUID companyId, LocalDate date, TripStatus tripStatus,
            Collection<StopExecutionStatus> outstanding) {
        return stops.countOutstandingForDay(companyId, date, tripStatus, outstanding);
    }

    @Override
    public long countOutstandingPastWindowForDay(UUID companyId, LocalDate date, TripStatus tripStatus,
            Collection<StopExecutionStatus> outstanding, LocalTime cutoff) {
        return stops.countOutstandingPastWindowForDay(companyId, date, tripStatus, outstanding, cutoff);
    }

    @Override
    public List<TripStop> findByTripIds(Collection<UUID> tripIds) {
        return stops.findByTripIds(tripIds);
    }

    @Override
    public List<TripStop> findEtaMissingWindowForDay(UUID companyId, java.time.LocalDate date,
            java.util.Collection<TripStatus> activeStatuses,
            java.util.Collection<StopExecutionStatus> outstanding, int limit) {
        return stops.findEtaMissingWindowForDay(companyId, date, activeStatuses, outstanding, PageRequest.of(0, limit));
    }

    @Override
    public List<TripStop> findOutstandingForDay(UUID companyId, LocalDate date, TripStatus tripStatus,
            Collection<StopExecutionStatus> outstanding, int limit) {
        return stops.findOutstandingForDay(companyId, date, tripStatus, outstanding, PageRequest.of(0, limit));
    }

    @Override
    public StopServiceTotals serviceTotalsForRange(UUID companyId, LocalDate from, LocalDate to, String zone) {
        return stops.serviceTotalsForRange(companyId, from, to, zone);
    }
}
