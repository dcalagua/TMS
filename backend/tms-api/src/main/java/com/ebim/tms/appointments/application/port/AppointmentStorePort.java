package com.ebim.tms.appointments.application.port;

import com.ebim.tms.appointments.domain.Appointment;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where dock bookings are kept ({@code tms.appointment}, V41). Implemented in {@code infrastructure}
 * over the JPA repository; the method names are the repository's on purpose, so the query each one
 * runs is obvious from the call site. Every finder carries the company predicate.
 */
public interface AppointmentStorePort {

    Optional<Appointment> findByIdAndCompanyId(UUID id, UUID companyId);

    List<Appointment> findByCompanyIdAndTripIdOrderByWindowStartAsc(UUID companyId, UUID tripId);

    /**
     * Bookings that already hold this door across a window - every status but {@code CANCELLED} and
     * {@code NO_SHOW}, as {@code ex_appointment_no_double_booking}. The readable half of the
     * no-double-booking rule; the constraint is the guarantee.
     */
    List<Appointment> findConflicting(UUID companyId, UUID resourceId, OffsetDateTime windowStart,
            OffsetDateTime windowEnd, UUID excludeId);

    /** A whole site's day, across every door. */
    List<Appointment> findForLocationBetween(UUID companyId, UUID locationId, OffsetDateTime from,
            OffsetDateTime to);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    Appointment saveAndFlush(Appointment appointment);
}
