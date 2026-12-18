package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.application.PlanningRunFilter;
import com.ebim.tms.planning.domain.PlanningRun;
import com.ebim.tms.planning.domain.PlanningRunStatus;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where planning runs are kept ({@code tms.planning_run}). Implemented in {@code infrastructure} over the
 * JPA repository; the method names are the repository's on purpose, so the query each one runs is obvious
 * from the call site.
 */
public interface PlanningRunStorePort {

    /**
     * The caller-facing half of {@code uq_planning_run_open_scope}: one open draft per
     * company/origin/planning date. Checked before the insert so the planner gets a sentence
     * instead of a constraint name; the partial unique index remains the backstop for a race.
     */
    boolean existsByCompanyIdAndOriginIdAndPlanningDateAndStatus(UUID companyId, UUID originId,
            LocalDate planningDate, PlanningRunStatus status);

    List<PlanningRun> findAllById(Iterable<UUID> ids);

    Optional<PlanningRun> findByIdAndCompanyId(UUID id, UUID companyId);

    /**
     * The batched sibling of {@link #findByIdAndCompanyId}: resolves the runs a whole board's
     * worth of trips belong to in one query, so {@code TripViewAssembler} can put each shipment's
     * plan number, planning date and origin on it without a lookup per trip. The company
     * predicate is in the query, not applied afterwards in Java - a row of another tenant must
     * never be loaded at all.
     */
    List<PlanningRun> findByIdInAndCompanyId(Collection<UUID> ids, UUID companyId);

    /**
     * The next value of {@code tms.planning_run_number_seq} - {@code PlanningRunService} formats
     * it into {@code plan_number}. A plain {@code nextval()} call, not an entity read, so it
     * never participates in optimistic locking or the persistence context (the same shape as
     * {@code TransportOrderRepository.nextOrderNumberValue}).
     */
    long nextPlanNumberValue();

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    PlanningRun saveAndFlush(PlanningRun entity);

    /**
     * One page of the company's planning runs that match the filter, in the order given. The order is the service's
     * decision (its sortable properties and default); the store only runs it.
     */
    PageResponse<PlanningRun> findPage(UUID companyId, PlanningRunFilter filter, List<SortTerm> order, int page,
            int size);
}
