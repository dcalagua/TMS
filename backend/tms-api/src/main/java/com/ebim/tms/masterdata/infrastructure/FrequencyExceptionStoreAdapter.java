package com.ebim.tms.masterdata.infrastructure;

import com.ebim.tms.masterdata.application.port.FrequencyExceptionStorePort;
import com.ebim.tms.masterdata.domain.FrequencyException;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link FrequencyExceptionStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class FrequencyExceptionStoreAdapter implements FrequencyExceptionStorePort {

    private final FrequencyExceptionRepository exceptions;

    public FrequencyExceptionStoreAdapter(FrequencyExceptionRepository exceptions) {
        this.exceptions = exceptions;
    }

    @Override
    public boolean existsByFrequencyIdAndExceptionDate(UUID frequencyId, LocalDate exceptionDate) {
        return exceptions.existsByFrequencyIdAndExceptionDate(frequencyId, exceptionDate);
    }

    @Override
    public Optional<FrequencyException> findByFrequencyIdAndExceptionDate(UUID frequencyId, LocalDate exceptionDate) {
        return exceptions.findByFrequencyIdAndExceptionDate(frequencyId, exceptionDate);
    }

    @Override
    public List<FrequencyException> findByFrequencyIdInAndExceptionDate(Collection<UUID> frequencyIds,
            LocalDate exceptionDate) {
        return exceptions.findByFrequencyIdInAndExceptionDate(frequencyIds, exceptionDate);
    }

    @Override
    public List<FrequencyException> findByFrequencyIdOrderByExceptionDateAsc(UUID frequencyId) {
        return exceptions.findByFrequencyIdOrderByExceptionDateAsc(frequencyId);
    }

    @Override
    public Optional<FrequencyException> findByIdAndFrequencyId(UUID id, UUID frequencyId) {
        return exceptions.findByIdAndFrequencyId(id, frequencyId);
    }

    @Override
    public FrequencyException saveAndFlush(FrequencyException entity) {
        return exceptions.saveAndFlush(entity);
    }

    @Override
    public void delete(FrequencyException entity) {
        exceptions.delete(entity);
    }
}
