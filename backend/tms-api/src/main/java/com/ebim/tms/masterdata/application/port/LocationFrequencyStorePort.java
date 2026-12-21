package com.ebim.tms.masterdata.application.port;

import com.ebim.tms.masterdata.domain.LocationFrequency;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where the frequencies assigned to a location are kept. Implemented in {@code infrastructure} over the
 * JPA repository; the method names are the repository's on purpose, so the query each one runs is obvious
 * from the call site.
 */
public interface LocationFrequencyStorePort {

    boolean existsByLocationIdAndFrequencyIdAndActiveTrue(UUID locationId, UUID frequencyId);

    boolean existsByLocationIdAndFrequencyIdAndActiveTrueAndIdNot(UUID locationId, UUID frequencyId, UUID id);

    Optional<LocationFrequency> findByIdAndLocationIdAndCompanyId(UUID id, UUID locationId, UUID companyId);

    List<LocationFrequency> findByLocationIdAndCompanyIdOrderByEffectiveFromAsc(UUID locationId, UUID companyId);

    /**  The batched form, for a release board resolving every destination of a page at once (ADR-014). */
    List<LocationFrequency> findByLocationIdInAndCompanyIdOrderByEffectiveFromAsc(Collection<UUID> locationIds,
            UUID companyId);

    LocationFrequency save(LocationFrequency entity);

    /** Inserts and flushes at once, so the returned row already carries its timestamps. */
    LocationFrequency saveAndFlush(LocationFrequency entity);

    void delete(LocationFrequency entity);
}
