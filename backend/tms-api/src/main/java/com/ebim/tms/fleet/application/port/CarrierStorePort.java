package com.ebim.tms.fleet.application.port;

import com.ebim.tms.fleet.application.CarrierFilter;
import com.ebim.tms.fleet.domain.Carrier;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where carriers are kept ({@code tms.carrier}). Implemented in {@code infrastructure} over the JPA
 * repository; the method names are the repository's on purpose, so the query each one runs is obvious from
 * the call site.
 */
public interface CarrierStorePort {

    boolean existsByCompanyIdAndCode(UUID companyId, String code);

    boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id);

    boolean existsByCompanyIdAndTaxIdTypeAndTaxIdValue(UUID companyId, String taxIdType, String taxIdValue);

    boolean existsByCompanyIdAndTaxIdTypeAndTaxIdValueAndIdNot(UUID companyId, String taxIdType, String taxIdValue,
            UUID id);

    /**  Which of a bulk import file's codes this company already holds - see {@code CarrierImportService}. */
    List<Carrier> findByCompanyIdAndCodeIn(UUID companyId, Collection<String> codes);

    Optional<Carrier> findByIdAndCompanyId(UUID id, UUID companyId);

    /**
     * The batched sibling of {@link #findByIdAndCompanyId}, for resolving a page's worth of
     * references in one query. The company predicate is in the query rather than applied to the
     * result in Java: a row of another tenant must never be loaded at all, not merely discarded
     * after loading.
     */
    List<Carrier> findByIdInAndCompanyId(Collection<UUID> ids, UUID companyId);

    List<Carrier> findAllById(Iterable<UUID> ids);

    Carrier save(Carrier entity);

    List<Carrier> saveAll(Iterable<Carrier> entities);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    Carrier saveAndFlush(Carrier entity);

    void flush();

    /**
     * One page of the company's carriers that match the filter, in the order given. The order is the
     * service's decision (its sortable properties and default); the store only runs it.
     */
    PageResponse<Carrier> findPage(UUID companyId, CarrierFilter filter, List<SortTerm> order, int page, int size);
}
