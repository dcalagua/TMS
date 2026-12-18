package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.PlanningRunFilter;
import com.ebim.tms.planning.application.port.PlanningRunStorePort;
import com.ebim.tms.planning.domain.PlanningRun;
import com.ebim.tms.planning.domain.PlanningRunStatus;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link PlanningRunStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class PlanningRunStoreAdapter implements PlanningRunStorePort {

    private final PlanningRunRepository runs;

    public PlanningRunStoreAdapter(PlanningRunRepository runs) {
        this.runs = runs;
    }

    @Override
    public boolean existsByCompanyIdAndOriginIdAndPlanningDateAndStatus(UUID companyId, UUID originId,
            LocalDate planningDate, PlanningRunStatus status) {
        return runs.existsByCompanyIdAndOriginIdAndPlanningDateAndStatus(companyId, originId, planningDate, status);
    }

    @Override
    public List<PlanningRun> findAllById(Iterable<UUID> ids) {
        return runs.findAllById(ids);
    }

    @Override
    public Optional<PlanningRun> findByIdAndCompanyId(UUID id, UUID companyId) {
        return runs.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public List<PlanningRun> findByIdInAndCompanyId(Collection<UUID> ids, UUID companyId) {
        return runs.findByIdInAndCompanyId(ids, companyId);
    }

    @Override
    public long nextPlanNumberValue() {
        return runs.nextPlanNumberValue();
    }

    @Override
    public PlanningRun saveAndFlush(PlanningRun entity) {
        return runs.saveAndFlush(entity);
    }

    @Override
    public PageResponse<PlanningRun> findPage(UUID companyId, PlanningRunFilter filter, List<SortTerm> order, int page,
            int size) {
        var specification = PlanningRunSpecifications.matching(companyId, filter.planNumber(), filter.originId(),
                filter.planningDateFrom(), filter.planningDateTo(), filter.status());
        return SpringDataPages.response(runs.findAll(specification, SpringDataPages.request(page, size, order)),
                page, size);
    }
}
