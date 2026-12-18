package com.ebim.tms.masterdata.application.port;

import com.ebim.tms.masterdata.domain.FrequencyException;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where the exception dates of a delivery frequency are kept. Implemented in {@code infrastructure} over
 * the JPA repository; the method names are the repository's on purpose, so the query each one runs is
 * obvious from the call site.
 */
public interface FrequencyExceptionStorePort {

    boolean existsByFrequencyIdAndExceptionDate(UUID frequencyId, LocalDate exceptionDate);

    /**  The single override, if any, {@code LocationEligibilityService} must check before the weekly rule. */
    Optional<FrequencyException> findByFrequencyIdAndExceptionDate(UUID frequencyId, LocalDate exceptionDate);

    /**  One date's exceptions for several frequencies at once, each already resolved in the company. */
    List<FrequencyException> findByFrequencyIdInAndExceptionDate(Collection<UUID> frequencyIds,
            LocalDate exceptionDate);

    List<FrequencyException> findByFrequencyIdOrderByExceptionDateAsc(UUID frequencyId);

    Optional<FrequencyException> findByIdAndFrequencyId(UUID id, UUID frequencyId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    FrequencyException saveAndFlush(FrequencyException entity);

    void delete(FrequencyException entity);
}
