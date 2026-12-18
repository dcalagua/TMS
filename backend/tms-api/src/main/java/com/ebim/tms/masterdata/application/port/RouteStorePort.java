package com.ebim.tms.masterdata.application.port;

import com.ebim.tms.masterdata.application.RouteFilter;
import com.ebim.tms.masterdata.domain.Route;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where route templates are kept ({@code tms.route}). Implemented in {@code infrastructure} over the JPA
 * repository; the method names are the repository's on purpose, so the query each one runs is obvious from
 * the call site.
 */
public interface RouteStorePort {

    boolean existsByCompanyIdAndCode(UUID companyId, String code);

    boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id);

    Optional<Route> findByIdAndCompanyId(UUID id, UUID companyId);

    Route save(Route entity);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    Route saveAndFlush(Route entity);

    /**
     * One page of the company's routes that match the filter, in the order given. The order is the
     * service's decision (its sortable properties and default); the store only runs it.
     */
    PageResponse<Route> findPage(UUID companyId, RouteFilter filter, List<SortTerm> order, int page, int size);
}
