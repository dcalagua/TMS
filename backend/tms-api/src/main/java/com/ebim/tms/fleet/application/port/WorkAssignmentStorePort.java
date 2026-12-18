package com.ebim.tms.fleet.application.port;

import com.ebim.tms.fleet.domain.WorkAssignment;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where daily work assignments are kept. Implemented in {@code infrastructure} over the JPA repository;
 * the method names are the repository's on purpose, so the query each one runs is obvious from the call
 * site.
 */
public interface WorkAssignmentStorePort {

    List<WorkAssignment> findByCompanyIdAndOperationalDateOrderByCreatedAtAsc(UUID companyId, LocalDate date);

    Optional<WorkAssignment> findByIdAndCompanyId(UUID id, UUID companyId);

    Optional<WorkAssignment> findByIdAndCompanyIdForUpdate(UUID id, UUID companyId);

    WorkAssignment save(WorkAssignment entity);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    WorkAssignment saveAndFlush(WorkAssignment entity);
}
