package com.ebim.tms.masterdata.application.port;

import com.ebim.tms.masterdata.application.MaterialProfileFilter;
import com.ebim.tms.masterdata.domain.MaterialProfile;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where materials' physical profiles are kept ({@code tms.material_profile}). Implemented in {@code
 * infrastructure} over the JPA repository; the method names are the repository's on purpose, so the query
 * each one runs is obvious from the call site.
 */
public interface MaterialProfileStorePort {

    Optional<MaterialProfile> findByCompanyIdAndMaterialCode(UUID companyId, String materialCode);

    Optional<MaterialProfile> findByIdAndCompanyId(UUID id, UUID companyId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    MaterialProfile saveAndFlush(MaterialProfile entity);

    /**
     * One page of the company's material profiles that match the filter, in the order given. The order is the
     * service's decision (its sortable properties and default); the store only runs it.
     */
    PageResponse<MaterialProfile> findPage(UUID companyId, MaterialProfileFilter filter, List<SortTerm> order,
            int page, int size);
}
