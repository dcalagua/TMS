package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.port.TripExceptionStorePort;
import com.ebim.tms.planning.domain.TripException;
import com.ebim.tms.planning.domain.TripExceptionStatus;
import com.ebim.tms.planning.domain.TripExceptionType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/** {@link TripExceptionStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class TripExceptionStoreAdapter implements TripExceptionStorePort {

    private final TripExceptionRepository exceptions;

    public TripExceptionStoreAdapter(TripExceptionRepository exceptions) {
        this.exceptions = exceptions;
    }

    @Override
    public List<TripExceptionCount> countByStatusAndTripIds(UUID companyId, TripExceptionStatus status,
            Collection<UUID> tripIds) {
        return exceptions.countByStatusAndTripIds(companyId, status, tripIds);
    }

    @Override
    public long countByStatusForDay(UUID companyId, TripExceptionStatus status, LocalDate date) {
        return exceptions.countByStatusForDay(companyId, status, date);
    }

    @Override
    public List<ExceptionDailyCount> countDailyByStatusForRange(UUID companyId, LocalDate from, LocalDate to) {
        return exceptions.countDailyByStatusForRange(companyId, from, to);
    }

    @Override
    public List<TripException> findByCompanyIdAndTripIdAndExceptionTypeAndStatus(UUID companyId, UUID tripId,
            TripExceptionType exceptionType, TripExceptionStatus status) {
        return exceptions.findByCompanyIdAndTripIdAndExceptionTypeAndStatus(companyId, tripId, exceptionType, status);
    }

    @Override
    public List<TripException> findByCompanyIdAndTripIdOrderByReportedAtDesc(UUID companyId, UUID tripId) {
        return exceptions.findByCompanyIdAndTripIdOrderByReportedAtDesc(companyId, tripId);
    }

    @Override
    public Optional<TripException> findByIdAndCompanyId(UUID id, UUID companyId) {
        return exceptions.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public List<TripException> findByStatusForDay(UUID companyId, TripExceptionStatus status, LocalDate date,
            int limit) {
        return exceptions.findByStatusForDay(companyId, status, date, PageRequest.of(0, limit));
    }

    @Override
    public TripException saveAndFlush(TripException entity) {
        return exceptions.saveAndFlush(entity);
    }
}
