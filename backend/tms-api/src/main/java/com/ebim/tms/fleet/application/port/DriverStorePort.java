package com.ebim.tms.fleet.application.port;

import com.ebim.tms.fleet.application.DriverFilter;
import com.ebim.tms.fleet.domain.Driver;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where drivers are kept ({@code tms.driver}). Implemented in {@code infrastructure} over the JPA
 * repository; the method names are the repository's on purpose, so the query each one runs is obvious from
 * the call site.
 */
public interface DriverStorePort {

    boolean existsByCompanyIdAndCode(UUID companyId, String code);

    boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id);

    boolean existsByCompanyIdAndDocumentTypeAndDocumentNumber(UUID companyId, String documentType,
            String documentNumber);

    boolean existsByCompanyIdAndDocumentTypeAndDocumentNumberAndIdNot(UUID companyId, String documentType,
            String documentNumber, UUID id);

    boolean existsByCompanyIdAndLicenseNumber(UUID companyId, String licenseNumber);

    boolean existsByCompanyIdAndLicenseNumberAndIdNot(UUID companyId, String licenseNumber, UUID id);

    /**  The active fleet, for the missing-mandatory-documents report (V72). */
    List<Driver> findByCompanyIdAndActiveTrue(UUID companyId);

    Optional<Driver> findByIdAndCompanyId(UUID id, UUID companyId);

    /**
     * The batched sibling of {@link #findByIdAndCompanyId} - see
     * {@link VehicleStorePort#findByIdInAndCompanyId} for why the company predicate is in the
     * query rather than applied to the result in Java.
     */
    List<Driver> findByIdInAndCompanyId(Collection<UUID> ids, UUID companyId);

    Driver save(Driver entity);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    Driver saveAndFlush(Driver entity);

    /**
     * One page of the company's drivers that match the filter, in the order given. The order is the
     * service's decision (its sortable properties and default); the store only runs it.
     */
    PageResponse<Driver> findPage(UUID companyId, DriverFilter filter, LocalDate today, List<SortTerm> order,
            int page, int size);
}
