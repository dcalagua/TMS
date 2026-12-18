package com.ebim.tms.appointments.infrastructure;

import com.ebim.tms.appointments.application.port.AppointmentStorePort;
import com.ebim.tms.appointments.domain.Appointment;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@link AppointmentStorePort} over Spring Data. A pass-through on purpose: the queries, the flush,
 * the transaction and the exception translation (the double-booking constraint included) are the
 * repository's; what changed is that the application sees an interface of its own (J-02).
 */
@Component
public class AppointmentStoreAdapter implements AppointmentStorePort {

    private final AppointmentRepository appointments;

    public AppointmentStoreAdapter(AppointmentRepository appointments) {
        this.appointments = appointments;
    }

    @Override
    public Optional<Appointment> findByIdAndCompanyId(UUID id, UUID companyId) {
        return appointments.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public List<Appointment> findByCompanyIdAndTripIdOrderByWindowStartAsc(UUID companyId, UUID tripId) {
        return appointments.findByCompanyIdAndTripIdOrderByWindowStartAsc(companyId, tripId);
    }

    @Override
    public List<Appointment> findConflicting(UUID companyId, UUID resourceId, OffsetDateTime windowStart,
            OffsetDateTime windowEnd, UUID excludeId) {
        return appointments.findConflicting(companyId, resourceId, windowStart, windowEnd, excludeId);
    }

    @Override
    public List<Appointment> findForLocationBetween(UUID companyId, UUID locationId, OffsetDateTime from,
            OffsetDateTime to) {
        return appointments.findForLocationBetween(companyId, locationId, from, to);
    }

    @Override
    public Appointment saveAndFlush(Appointment appointment) {
        return appointments.saveAndFlush(appointment);
    }
}
