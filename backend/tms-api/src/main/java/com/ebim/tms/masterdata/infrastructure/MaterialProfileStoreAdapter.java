package com.ebim.tms.masterdata.infrastructure;

import com.ebim.tms.masterdata.application.MaterialProfileFilter;
import com.ebim.tms.masterdata.application.port.MaterialProfileStorePort;
import com.ebim.tms.masterdata.domain.MaterialProfile;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link MaterialProfileStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class MaterialProfileStoreAdapter implements MaterialProfileStorePort {

    private final MaterialProfileRepository profiles;

    public MaterialProfileStoreAdapter(MaterialProfileRepository profiles) {
        this.profiles = profiles;
    }

    @Override
    public Optional<MaterialProfile> findByCompanyIdAndMaterialCode(UUID companyId, String materialCode) {
        return profiles.findByCompanyIdAndMaterialCode(companyId, materialCode);
    }

    @Override
    public Optional<MaterialProfile> findByIdAndCompanyId(UUID id, UUID companyId) {
        return profiles.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public MaterialProfile saveAndFlush(MaterialProfile entity) {
        return profiles.saveAndFlush(entity);
    }

    @Override
    public PageResponse<MaterialProfile> findPage(UUID companyId, MaterialProfileFilter filter, List<SortTerm> order,
            int page, int size) {
        var specification = MaterialProfileSpecifications.matching(companyId, filter.search());
        return SpringDataPages.response(profiles.findAll(specification, SpringDataPages.request(page, size, order)),
                page, size);
    }
}
