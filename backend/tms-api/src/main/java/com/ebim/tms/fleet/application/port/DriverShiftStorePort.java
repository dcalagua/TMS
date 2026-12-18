package com.ebim.tms.fleet.application.port;

import com.ebim.tms.fleet.domain.DriverShift;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where a driver's weekly shifts are kept. Implemented in {@code infrastructure} over the JPA repository;
 * the method names are the repository's on purpose, so the query each one runs is obvious from the call
 * site.
 */
public interface DriverShiftStorePort {

    Optional<DriverShift> findByCompanyIdAndDriverIdAndDayOfWeek(UUID companyId, UUID driverId, int dayOfWeek);

    List<DriverShift> findByCompanyIdAndDriverIdOrderByDayOfWeekAsc(UUID companyId, UUID driverId);

    Optional<DriverShift> findByIdAndCompanyId(UUID id, UUID companyId);

    DriverShift save(DriverShift entity);

    void delete(DriverShift entity);
}
