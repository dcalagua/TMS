package com.ebim.tms.fleet.infrastructure;

import com.ebim.tms.fleet.application.port.DriverShiftStorePort;
import com.ebim.tms.fleet.domain.DriverShift;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link DriverShiftStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class DriverShiftStoreAdapter implements DriverShiftStorePort {

    private final DriverShiftRepository shifts;

    public DriverShiftStoreAdapter(DriverShiftRepository shifts) {
        this.shifts = shifts;
    }

    @Override
    public Optional<DriverShift> findByCompanyIdAndDriverIdAndDayOfWeek(UUID companyId, UUID driverId,
            int dayOfWeek) {
        return shifts.findByCompanyIdAndDriverIdAndDayOfWeek(companyId, driverId, dayOfWeek);
    }

    @Override
    public List<DriverShift> findByCompanyIdAndDriverIdOrderByDayOfWeekAsc(UUID companyId, UUID driverId) {
        return shifts.findByCompanyIdAndDriverIdOrderByDayOfWeekAsc(companyId, driverId);
    }

    @Override
    public Optional<DriverShift> findByIdAndCompanyId(UUID id, UUID companyId) {
        return shifts.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public DriverShift save(DriverShift entity) {
        return shifts.save(entity);
    }

    @Override
    public void delete(DriverShift entity) {
        shifts.delete(entity);
    }
}
