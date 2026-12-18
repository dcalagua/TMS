package com.ebim.tms.fleet.infrastructure;

import com.ebim.tms.fleet.application.DriverFilter;
import com.ebim.tms.fleet.application.port.DriverStorePort;
import com.ebim.tms.fleet.domain.Driver;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link DriverStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class DriverStoreAdapter implements DriverStorePort {

    private final DriverRepository drivers;

    public DriverStoreAdapter(DriverRepository drivers) {
        this.drivers = drivers;
    }

    @Override
    public boolean existsByCompanyIdAndCode(UUID companyId, String code) {
        return drivers.existsByCompanyIdAndCode(companyId, code);
    }

    @Override
    public boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id) {
        return drivers.existsByCompanyIdAndCodeAndIdNot(companyId, code, id);
    }

    @Override
    public boolean existsByCompanyIdAndDocumentTypeAndDocumentNumber(UUID companyId, String documentType,
            String documentNumber) {
        return drivers.existsByCompanyIdAndDocumentTypeAndDocumentNumber(companyId, documentType, documentNumber);
    }

    @Override
    public boolean existsByCompanyIdAndDocumentTypeAndDocumentNumberAndIdNot(UUID companyId, String documentType,
            String documentNumber, UUID id) {
        return drivers.existsByCompanyIdAndDocumentTypeAndDocumentNumberAndIdNot(companyId, documentType,
                documentNumber, id);
    }

    @Override
    public boolean existsByCompanyIdAndLicenseNumber(UUID companyId, String licenseNumber) {
        return drivers.existsByCompanyIdAndLicenseNumber(companyId, licenseNumber);
    }

    @Override
    public boolean existsByCompanyIdAndLicenseNumberAndIdNot(UUID companyId, String licenseNumber, UUID id) {
        return drivers.existsByCompanyIdAndLicenseNumberAndIdNot(companyId, licenseNumber, id);
    }

    @Override
    public List<Driver> findByCompanyIdAndActiveTrue(UUID companyId) {
        return drivers.findByCompanyIdAndActiveTrue(companyId);
    }

    @Override
    public Optional<Driver> findByIdAndCompanyId(UUID id, UUID companyId) {
        return drivers.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public List<Driver> findByIdInAndCompanyId(Collection<UUID> ids, UUID companyId) {
        return drivers.findByIdInAndCompanyId(ids, companyId);
    }

    @Override
    public Driver save(Driver entity) {
        return drivers.save(entity);
    }

    @Override
    public Driver saveAndFlush(Driver entity) {
        return drivers.saveAndFlush(entity);
    }

    @Override
    public PageResponse<Driver> findPage(UUID companyId, DriverFilter filter, LocalDate today, List<SortTerm> order,
            int page, int size) {
        var specification = DriverSpecifications.matching(companyId, filter.code(), filter.name(), filter.carrierId(),
                filter.licenseStatus(), today, filter.active());
        return SpringDataPages.response(drivers.findAll(specification, SpringDataPages.request(page, size, order)),
                page, size);
    }
}
