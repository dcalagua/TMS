package com.ebim.tms.masterdata.application.port;

import com.ebim.tms.masterdata.application.FrequencyFilter;
import com.ebim.tms.masterdata.domain.Frequency;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where delivery frequencies are kept ({@code tms.frequency}). Implemented in {@code infrastructure} over
 * the JPA repository; the method names are the repository's on purpose, so the query each one runs is
 * obvious from the call site.
 */
public interface FrequencyStorePort {

    boolean existsByCompanyIdAndCode(UUID companyId, String code);

    boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id);

    Optional<Frequency> findByIdAndCompanyId(UUID id, UUID companyId);

    /**
     * The batched sibling of {@link #findByIdAndCompanyId}, with the weekly rules fetched in the same
     * query - a release board evaluates a handful of frequencies against many orders (ADR-014).
     */
    List<Frequency> findByIdInAndCompanyId(Collection<UUID> ids, UUID companyId);

    List<Frequency> findAllById(Iterable<UUID> ids);

    Frequency save(Frequency entity);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    Frequency saveAndFlush(Frequency entity);

    /**
     * One page of the company's frequencies that match the filter, in the order given. The order is the
     * service's decision (its sortable properties and default); the store only runs it.
     */
    PageResponse<Frequency> findPage(UUID companyId, FrequencyFilter filter, List<SortTerm> order, int page,
            int size);
}
