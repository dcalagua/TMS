package com.ebim.tms.fleet.infrastructure;

import com.ebim.tms.fleet.application.FleetDocumentFilter;
import com.ebim.tms.fleet.application.port.FleetDocumentStorePort;
import com.ebim.tms.fleet.domain.FleetDocument;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link FleetDocumentStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class FleetDocumentStoreAdapter implements FleetDocumentStorePort {

    private final FleetDocumentRepository documents;

    public FleetDocumentStoreAdapter(FleetDocumentRepository documents) {
        this.documents = documents;
    }

    @Override
    public List<FleetDocument> findByCompanyIdAndActiveTrue(UUID companyId) {
        return documents.findByCompanyIdAndActiveTrue(companyId);
    }

    @Override
    public List<FleetDocument> findByCompanyIdAndDriverIdInAndActiveTrue(UUID companyId, Collection<UUID> driverIds) {
        return documents.findByCompanyIdAndDriverIdInAndActiveTrue(companyId, driverIds);
    }

    @Override
    public List<FleetDocument> findByCompanyIdAndDriverIdOrderByDocumentTypeAscExpiresOnDesc(UUID companyId,
            UUID driverId) {
        return documents.findByCompanyIdAndDriverIdOrderByDocumentTypeAscExpiresOnDesc(companyId, driverId);
    }

    @Override
    public List<FleetDocument> findByCompanyIdAndVehicleIdInAndActiveTrue(UUID companyId,
            Collection<UUID> vehicleIds) {
        return documents.findByCompanyIdAndVehicleIdInAndActiveTrue(companyId, vehicleIds);
    }

    @Override
    public List<FleetDocument> findByCompanyIdAndVehicleIdOrderByDocumentTypeAscExpiresOnDesc(UUID companyId,
            UUID vehicleId) {
        return documents.findByCompanyIdAndVehicleIdOrderByDocumentTypeAscExpiresOnDesc(companyId, vehicleId);
    }

    @Override
    public Optional<FleetDocument> findByIdAndCompanyId(UUID id, UUID companyId) {
        return documents.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public FleetDocument saveAndFlush(FleetDocument entity) {
        return documents.saveAndFlush(entity);
    }

    @Override
    public PageResponse<FleetDocument> findPage(UUID companyId, FleetDocumentFilter filter, LocalDate today,
            int alertDays, List<SortTerm> order, int page, int size) {
        var specification = FleetDocumentSpecifications.matching(companyId, filter.subjectType(), filter.vehicleId(),
                filter.driverId(), filter.documentType(), filter.status(), today, alertDays, filter.active());
        return SpringDataPages.response(documents.findAll(specification, SpringDataPages.request(page, size, order)),
                page, size);
    }
}
