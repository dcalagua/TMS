package com.ebim.tms.fleet.application.port;

import com.ebim.tms.fleet.application.VehicleTypeFilter;
import com.ebim.tms.fleet.domain.VehicleType;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where vehicle types are kept ({@code tms.vehicle_type}). Implemented in {@code infrastructure} over the
 * JPA repository; the method names are the repository's on purpose, so the query each one runs is obvious
 * from the call site.
 */
public interface VehicleTypeStorePort {

    boolean existsByCompanyIdAndCode(UUID companyId, String code);

    boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id);

    /**
     *  Which of a bulk import file's codes this company already holds - see {@code VehicleTypeImportService}.
     */
    List<VehicleType> findByCompanyIdAndCodeIn(UUID companyId, Collection<String> codes);

    Optional<VehicleType> findByIdAndCompanyId(UUID id, UUID companyId);

    /**
     * The batched sibling of {@link #findByIdAndCompanyId}, for resolving a page's worth of
     * references in one query. The company predicate is in the query rather than applied to the
     * result in Java: a row of another tenant must never be loaded at all, not merely discarded
     * after loading.
     */
    List<VehicleType> findByIdInAndCompanyId(Collection<UUID> ids, UUID companyId);

    List<VehicleType> findAllById(Iterable<UUID> ids);

    VehicleType save(VehicleType entity);

    List<VehicleType> saveAll(Iterable<VehicleType> entities);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    VehicleType saveAndFlush(VehicleType entity);

    void flush();

    /**
     * One page of the company's vehicle types that match the filter, in the order given. The order is the
     * service's decision (its sortable properties and default); the store only runs it.
     */
    PageResponse<VehicleType> findPage(UUID companyId, VehicleTypeFilter filter, List<SortTerm> order, int page,
            int size);
}
