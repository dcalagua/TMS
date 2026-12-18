package com.ebim.tms.masterdata.application.port;

import com.ebim.tms.masterdata.application.ZoneFilter;
import com.ebim.tms.masterdata.domain.Zone;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where zones are kept ({@code tms.zone}). Implemented in {@code infrastructure} over the JPA repository;
 * the method names are the repository's on purpose, so the query each one runs is obvious from the call
 * site.
 */
public interface ZoneStorePort {

    boolean existsByCompanyIdAndCode(UUID companyId, String code);

    boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id);

    /**
     * Resolves a zone by the code a human or a sending system knows it as - the inbound
     * integration API takes codes, never uuids.
     */
    Optional<Zone> findByCompanyIdAndCode(UUID companyId, String code);

    /**
     *  Resolves every zone a bulk import file's rows reference, in one query - see {@code LocationImportService}.
     */
    List<Zone> findByCompanyIdAndCodeIn(UUID companyId, Collection<String> codes);

    Optional<Zone> findByIdAndCompanyId(UUID id, UUID companyId);

    List<Zone> findAllById(Iterable<UUID> ids);

    Zone save(Zone entity);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    Zone saveAndFlush(Zone entity);

    /**
     * One page of the company's zones that match the filter, in the order given. The order is the
     * service's decision (its sortable properties and default); the store only runs it.
     */
    PageResponse<Zone> findPage(UUID companyId, ZoneFilter filter, List<SortTerm> order, int page, int size);
}
