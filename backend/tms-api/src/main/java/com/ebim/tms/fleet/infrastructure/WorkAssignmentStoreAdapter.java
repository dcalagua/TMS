package com.ebim.tms.fleet.infrastructure;

import com.ebim.tms.fleet.application.port.WorkAssignmentStorePort;
import com.ebim.tms.fleet.domain.WorkAssignment;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link WorkAssignmentStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class WorkAssignmentStoreAdapter implements WorkAssignmentStorePort {

    private final WorkAssignmentRepository assignments;

    public WorkAssignmentStoreAdapter(WorkAssignmentRepository assignments) {
        this.assignments = assignments;
    }

    @Override
    public List<WorkAssignment> findByCompanyIdAndOperationalDateOrderByCreatedAtAsc(UUID companyId, LocalDate date) {
        return assignments.findByCompanyIdAndOperationalDateOrderByCreatedAtAsc(companyId, date);
    }

    @Override
    public Optional<WorkAssignment> findByIdAndCompanyId(UUID id, UUID companyId) {
        return assignments.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public Optional<WorkAssignment> findByIdAndCompanyIdForUpdate(UUID id, UUID companyId) {
        return assignments.findByIdAndCompanyIdForUpdate(id, companyId);
    }

    @Override
    public WorkAssignment save(WorkAssignment entity) {
        return assignments.save(entity);
    }

    @Override
    public WorkAssignment saveAndFlush(WorkAssignment entity) {
        return assignments.saveAndFlush(entity);
    }
}
