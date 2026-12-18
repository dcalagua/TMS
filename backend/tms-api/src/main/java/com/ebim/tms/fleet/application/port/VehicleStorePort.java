package com.ebim.tms.fleet.application.port;

import com.ebim.tms.fleet.application.VehicleFilter;
import com.ebim.tms.fleet.domain.Vehicle;
import com.ebim.tms.fleet.domain.VehicleAvailabilityStatus;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where vehicles are kept ({@code tms.vehicle}). Implemented in {@code infrastructure} over the JPA
 * repository; the method names are the repository's on purpose, so the query each one runs is obvious from
 * the call site.
 */
public interface VehicleStorePort {

    boolean existsByCompanyIdAndCode(UUID companyId, String code);

    boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id);

    boolean existsByCompanyIdAndLicensePlate(UUID companyId, String licensePlate);

    boolean existsByCompanyIdAndLicensePlateAndIdNot(UUID companyId, String licensePlate, UUID id);

    /**  The active fleet, for the missing-mandatory-documents report (V72). */
    List<Vehicle> findByCompanyIdAndActiveTrue(UUID companyId);

    /**
     * The assignable fleet, for {@code VehicleLookupService.findAssignableInCompany}: active and
     * currently available. Ordering is applied in Java, on the resolved effective capacity - see
     * that method.
     */
    List<Vehicle> findByCompanyIdAndActiveTrueAndAvailabilityStatus(UUID companyId,
            VehicleAvailabilityStatus availabilityStatus);

    /**
     *  Which of a bulk import file's codes/plates this company already holds - see {@code VehicleImportService}.
     */
    List<Vehicle> findByCompanyIdAndCodeIn(UUID companyId, Collection<String> codes);

    List<Vehicle> findByCompanyIdAndLicensePlateIn(UUID companyId, Collection<String> licensePlates);

    Optional<Vehicle> findByIdAndCompanyId(UUID id, UUID companyId);

    /**
     * The batched sibling of {@link #findByIdAndCompanyId}, for resolving a page's worth of
     * references in one query. The company predicate is in the query rather than applied to the
     * result in Java: a row of another tenant must never be loaded at all, not merely discarded
     * after loading.
     */
    List<Vehicle> findByIdInAndCompanyId(Collection<UUID> ids, UUID companyId);

    Vehicle save(Vehicle entity);

    List<Vehicle> saveAll(Iterable<Vehicle> entities);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    Vehicle saveAndFlush(Vehicle entity);

    void flush();

    /**
     * One page of the company's vehicles that match the filter, in the order given. The order is the
     * service's decision (its sortable properties and default); the store only runs it.
     */
    PageResponse<Vehicle> findPage(UUID companyId, VehicleFilter filter, List<SortTerm> order, int page, int size);
}
