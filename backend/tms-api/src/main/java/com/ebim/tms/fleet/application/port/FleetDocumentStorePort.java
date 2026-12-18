package com.ebim.tms.fleet.application.port;

import com.ebim.tms.fleet.application.FleetDocumentFilter;
import com.ebim.tms.fleet.domain.FleetDocument;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where vehicle and driver documents are kept. Implemented in {@code infrastructure} over the JPA
 * repository; the method names are the repository's on purpose, so the query each one runs is obvious from
 * the call site.
 */
public interface FleetDocumentStorePort {

    List<FleetDocument> findByCompanyIdAndActiveTrue(UUID companyId);

    List<FleetDocument> findByCompanyIdAndDriverIdInAndActiveTrue(UUID companyId, Collection<UUID> driverIds);

    List<FleetDocument> findByCompanyIdAndDriverIdOrderByDocumentTypeAscExpiresOnDesc(UUID companyId, UUID driverId);

    List<FleetDocument> findByCompanyIdAndVehicleIdInAndActiveTrue(UUID companyId, Collection<UUID> vehicleIds);

    List<FleetDocument> findByCompanyIdAndVehicleIdOrderByDocumentTypeAscExpiresOnDesc(UUID companyId,
            UUID vehicleId);

    Optional<FleetDocument> findByIdAndCompanyId(UUID id, UUID companyId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    FleetDocument saveAndFlush(FleetDocument entity);

    /**
     * One page of the company's fleet documents that match the filter, in the order given. The order is the
     * service's decision (its sortable properties and default); the store only runs it.
     */
    PageResponse<FleetDocument> findPage(UUID companyId, FleetDocumentFilter filter, LocalDate today, int alertDays,
            List<SortTerm> order, int page, int size);
}
