package com.ebim.tms.appointments.application.port;

import com.ebim.tms.appointments.domain.LocationResource;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where a site's docks are kept. Implemented in {@code infrastructure} over the JPA repository, with
 * its method names; every finder carries the company predicate.
 */
public interface LocationResourceStorePort {

    Optional<LocationResource> findByIdAndCompanyId(UUID id, UUID companyId);

    List<LocationResource> findByCompanyIdAndLocationIdOrderByCodeAsc(UUID companyId, UUID locationId);

    List<LocationResource> findByCompanyIdAndIdIn(UUID companyId, Collection<UUID> ids);

    boolean existsByLocationIdAndCode(UUID locationId, String code);

    boolean existsByLocationIdAndCodeAndIdNot(UUID locationId, String code, UUID id);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    LocationResource saveAndFlush(LocationResource resource);
}
