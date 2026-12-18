package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.TripFilter;
import com.ebim.tms.planning.application.port.TripStorePort;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/** {@link TripStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class TripStoreAdapter implements TripStorePort {

    private final TripRepository trips;

    public TripStoreAdapter(TripRepository trips) {
        this.trips = trips;
    }

    @Override
    public List<TripCount> countByPlanningRunIds(Collection<UUID> runIds, TripStatus excludedStatus) {
        return trips.countByPlanningRunIds(runIds, excludedStatus);
    }

    @Override
    public List<TripStatusCount> countByStatusForDay(UUID companyId, LocalDate date) {
        return trips.countByStatusForDay(companyId, date);
    }

    @Override
    public List<TripDailyStatusCount> countDailyByStatusForRange(UUID companyId, LocalDate from, LocalDate to) {
        return trips.countDailyByStatusForRange(companyId, from, to);
    }

    @Override
    public long countDepartedLateForDay(UUID companyId, LocalDate date) {
        return trips.countDepartedLateForDay(companyId, date);
    }

    @Override
    public long countOverdueDepartureForDay(UUID companyId, LocalDate date, OffsetDateTime now,
            Collection<TripStatus> statuses) {
        return trips.countOverdueDepartureForDay(companyId, date, now, statuses);
    }

    @Override
    public boolean existsByCompanyIdAndDriverIdAndPlanningDateAndStatusNotAndIdNot(UUID companyId, UUID driverId,
            LocalDate planningDate, TripStatus excludedStatus, UUID excludedTripId) {
        return trips.existsByCompanyIdAndDriverIdAndPlanningDateAndStatusNotAndIdNot(companyId, driverId, planningDate,
                excludedStatus, excludedTripId);
    }

    @Override
    public boolean existsByCompanyIdAndVehicleIdAndPlanningDateAndStatusNot(UUID companyId, UUID vehicleId,
            LocalDate planningDate, TripStatus excludedStatus) {
        return trips.existsByCompanyIdAndVehicleIdAndPlanningDateAndStatusNot(companyId, vehicleId, planningDate,
                excludedStatus);
    }

    @Override
    public boolean existsByCompanyIdAndVehicleIdAndPlanningDateAndStatusNotAndIdNot(UUID companyId, UUID vehicleId,
            LocalDate planningDate, TripStatus excludedStatus, UUID excludedTripId) {
        return trips.existsByCompanyIdAndVehicleIdAndPlanningDateAndStatusNotAndIdNot(companyId, vehicleId,
                planningDate, excludedStatus, excludedTripId);
    }

    @Override
    public List<Trip> findAllById(Iterable<UUID> ids) {
        return trips.findAllById(ids);
    }

    @Override
    public List<Trip> findAwaitingCarrierVehicleForDay(UUID companyId, LocalDate date,
            Collection<TripStatus> statuses) {
        return trips.findAwaitingCarrierVehicleForDay(companyId, date, statuses);
    }

    @Override
    public List<Trip> findAwaitingDepartureWithResourcesForDay(UUID companyId, LocalDate date,
            Collection<TripStatus> statuses) {
        return trips.findAwaitingDepartureWithResourcesForDay(companyId, date, statuses);
    }

    @Override
    public List<Trip> findByCompanyIdAndPlanningDateAndStatusIn(UUID companyId, LocalDate planningDate,
            Collection<TripStatus> statuses, int limit) {
        return trips.findByCompanyIdAndPlanningDateAndStatusIn(companyId, planningDate, statuses,
                PageRequest.of(0, limit));
    }

    @Override
    public List<Trip> findByCompanyIdAndPlanningDateBetweenAndStatusNotOrderByPlanningDateAscIdAsc(UUID companyId,
            LocalDate from, LocalDate to, TripStatus excluded, int limit) {
        return trips.findByCompanyIdAndPlanningDateBetweenAndStatusNotOrderByPlanningDateAscIdAsc(companyId, from, to,
                excluded, PageRequest.of(0, limit));
    }

    @Override
    public Optional<Trip> findByIdAndCompanyId(UUID id, UUID companyId) {
        return trips.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public Optional<Trip> findByIdAndCompanyIdForAssignment(UUID id, UUID companyId) {
        return trips.findByIdAndCompanyIdForAssignment(id, companyId);
    }

    @Override
    public Optional<Trip> findByIdAndCompanyIdForUpdate(UUID id, UUID companyId) {
        return trips.findByIdAndCompanyIdForUpdate(id, companyId);
    }

    @Override
    public List<Trip> findByIdInAndCompanyId(Collection<UUID> ids, UUID companyId) {
        return trips.findByIdInAndCompanyId(ids, companyId);
    }

    @Override
    public List<Trip> findByPlanningRunIdOrderByTripNumberAsc(UUID planningRunId) {
        return trips.findByPlanningRunIdOrderByTripNumberAsc(planningRunId);
    }

    @Override
    public Optional<Trip> findByShipmentNumberAndCompanyId(String shipmentNumber, UUID companyId) {
        return trips.findByShipmentNumberAndCompanyId(shipmentNumber, companyId);
    }

    @Override
    public Optional<Trip> findByShipmentNumberAndCompanyIdForUpdate(String shipmentNumber, UUID companyId) {
        return trips.findByShipmentNumberAndCompanyIdForUpdate(shipmentNumber, companyId);
    }

    @Override
    public Optional<TripStatusRow> findStatusRow(UUID id, UUID companyId) {
        return trips.findStatusRow(id, companyId);
    }

    @Override
    public int maxTripNumber(UUID planningRunId) {
        return trips.maxTripNumber(planningRunId);
    }

    @Override
    public long nextShipmentNumberValue() {
        return trips.nextShipmentNumberValue();
    }

    @Override
    public Trip save(Trip entity) {
        return trips.save(entity);
    }

    @Override
    public Trip saveAndFlush(Trip entity) {
        return trips.saveAndFlush(entity);
    }

    @Override
    public List<SequenceSavingRow> sequenceSavings(UUID companyId, LocalDate from, LocalDate to, TripStatus excluded) {
        return trips.sequenceSavings(companyId, from, to, excluded);
    }

    @Override
    public TripUtilizationTotals utilizationForRange(UUID companyId, LocalDate from, LocalDate to) {
        return trips.utilizationForRange(companyId, from, to);
    }

    @Override
    public PageResponse<Trip> findPage(UUID companyId, TripFilter filter, List<SortTerm> order, int page,
            int size) {
        return SpringDataPages.response(trips.findAll(TripSpecifications.matching(companyId, filter),
                SpringDataPages.request(page, size, order)), page, size);
    }
}
