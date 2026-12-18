package com.ebim.tms.masterdata.infrastructure;

import com.ebim.tms.masterdata.application.LocationFilter;
import com.ebim.tms.masterdata.application.port.LocationStorePort;
import com.ebim.tms.masterdata.domain.Location;
import com.ebim.tms.masterdata.domain.LocationRole;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.geocoding.GeoPrecision;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/** {@link LocationStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class LocationStoreAdapter implements LocationStorePort {

    private final LocationRepository locations;

    public LocationStoreAdapter(LocationRepository locations) {
        this.locations = locations;
    }

    @Override
    public long countByCompanyIdAndActiveTrueAndGeoPrecisionIn(UUID companyId,
            Collection<com.ebim.tms.shared.geocoding.GeoPrecision> precisions) {
        return locations.countByCompanyIdAndActiveTrueAndGeoPrecisionIn(companyId, precisions);
    }

    @Override
    public long countByCompanyIdAndActiveTrueAndLatitudeIsNull(UUID companyId) {
        return locations.countByCompanyIdAndActiveTrueAndLatitudeIsNull(companyId);
    }

    @Override
    public long countByCompanyIdAndActiveTrueAndLatitudeIsNullAndCodeGreaterThan(UUID companyId, String afterCode) {
        return locations.countByCompanyIdAndActiveTrueAndLatitudeIsNullAndCodeGreaterThan(companyId, afterCode);
    }

    @Override
    public boolean existsByCompanyIdAndCode(UUID companyId, String code) {
        return locations.existsByCompanyIdAndCode(companyId, code);
    }

    @Override
    public boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id) {
        return locations.existsByCompanyIdAndCodeAndIdNot(companyId, code, id);
    }

    @Override
    public boolean existsByCompanyIdAndExternalSystemAndExternalReference(UUID companyId, String externalSystem,
            String externalReference) {
        return locations.existsByCompanyIdAndExternalSystemAndExternalReference(companyId, externalSystem,
                externalReference);
    }

    @Override
    public boolean existsByCompanyIdAndExternalSystemAndExternalReferenceAndIdNot(UUID companyId,
            String externalSystem, String externalReference, UUID id) {
        return locations.existsByCompanyIdAndExternalSystemAndExternalReferenceAndIdNot(companyId, externalSystem,
                externalReference, id);
    }

    @Override
    public Optional<Location> findByCompanyIdAndCode(UUID companyId, String code) {
        return locations.findByCompanyIdAndCode(companyId, code);
    }

    @Override
    public List<Location> findByCompanyIdAndCodeIn(UUID companyId, Collection<String> codes) {
        return locations.findByCompanyIdAndCodeIn(companyId, codes);
    }

    @Override
    public Optional<Location> findByCompanyIdAndExternalSystemAndExternalReference(UUID companyId,
            String externalSystem, String externalReference) {
        return locations.findByCompanyIdAndExternalSystemAndExternalReference(companyId, externalSystem,
                externalReference);
    }

    @Override
    public Optional<Location> findByIdAndCompanyId(UUID id, UUID companyId) {
        return locations.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public List<Location> findByIdInAndCompanyId(Collection<UUID> ids, UUID companyId) {
        return locations.findByIdInAndCompanyId(ids, companyId);
    }

    @Override
    public Optional<Location> findUsableAs(UUID id, UUID companyId, LocationRole role) {
        return locations.findUsableAs(id, companyId, role);
    }

    @Override
    public List<Location> findUsableAsByIds(Collection<UUID> ids, UUID companyId, LocationRole role) {
        return locations.findUsableAsByIds(ids, companyId, role);
    }

    @Override
    public List<Location> findAllById(Iterable<UUID> ids) {
        return locations.findAllById(ids);
    }

    @Override
    public Location save(Location entity) {
        return locations.save(entity);
    }

    @Override
    public List<Location> saveAll(Iterable<Location> entities) {
        return locations.saveAll(entities);
    }

    @Override
    public Location saveAndFlush(Location entity) {
        return locations.saveAndFlush(entity);
    }

    @Override
    public void flush() {
        locations.flush();
    }

    @Override
    public List<Location> findByCompanyIdAndActiveTrueAndLatitudeIsNullAndCodeGreaterThanOrderByCodeAsc(
            UUID companyId, String afterCode, int limit) {
        return locations.findByCompanyIdAndActiveTrueAndLatitudeIsNullAndCodeGreaterThanOrderByCodeAsc(companyId,
                afterCode, PageRequest.of(0, limit));
    }

    @Override
    public List<Location> findByCompanyIdAndActiveTrueAndLatitudeIsNullOrderByCodeAsc(UUID companyId, int limit) {
        return locations.findByCompanyIdAndActiveTrueAndLatitudeIsNullOrderByCodeAsc(companyId, PageRequest.of(0,
                limit));
    }

    @Override
    public List<Location> findByCompanyIdAndActiveTrueAndGeoPrecisionInOrderByCodeAsc(UUID companyId,
            Collection<GeoPrecision> precisions, int limit) {
        return locations.findByCompanyIdAndActiveTrueAndGeoPrecisionInOrderByCodeAsc(companyId, precisions,
                PageRequest.of(0, limit));
    }

    @Override
    public PageResponse<Location> findPage(UUID companyId, LocationFilter filter, List<SortTerm> order, int page,
            int size) {
        var specification = LocationSpecifications.matching(companyId, filter.search(), filter.type(), filter.role(),
                filter.zoneId(), filter.active());
        return SpringDataPages.response(locations.findAll(specification, SpringDataPages.request(page, size, order)),
                page, size);
    }
}
