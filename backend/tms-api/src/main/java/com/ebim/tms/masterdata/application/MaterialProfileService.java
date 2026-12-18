package com.ebim.tms.masterdata.application;

import com.ebim.tms.masterdata.application.port.MaterialProfileStorePort;
import com.ebim.tms.masterdata.domain.MaterialProfile;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.security.CompanyScope;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The human read side of material profiles (ADR-022 section 1). Read only by design: the warehouse
 * owns the profile and writes it through {@link MaterialProfileIntakeService}; a screen that edited
 * it would be a second owner whose corrections the next synchronisation silently undoes.
 */
@Service
public class MaterialProfileService {

    private static final Set<String> SORTABLE_PROPERTIES =
            Set.of("materialCode", "sourceUpdatedAt", "updatedAt");

    private final MaterialProfileStorePort profileStore;

    public MaterialProfileService(MaterialProfileStorePort profileStore) {
        this.profileStore = profileStore;
    }

    @Transactional(readOnly = true)
    public PageResponse<MaterialProfileView> list(CompanyScope scope, MaterialProfileFilter filter,
            PageQuery pageQuery) {
        PageResponse<MaterialProfile> page = profileStore.findPage(scope.companyId(), filter, order(pageQuery),
                pageQuery.pageNumber(), pageQuery.pageSize());
        List<MaterialProfileView> content = page.content().stream().map(MaterialProfileView::from).toList();
        return new PageResponse<>(content, pageQuery.pageNumber(), pageQuery.pageSize(), page.totalElements());
    }

    @Transactional(readOnly = true)
    public MaterialProfileView get(CompanyScope scope, UUID id) {
        return profileStore.findByIdAndCompanyId(id, scope.companyId())
                .map(MaterialProfileView::from)
                .orElseThrow(() -> new ResourceNotFoundException("Material profile " + id + " was not found."));
    }

    /** The requested order (sortable properties only); by materialCode when none was asked for. */
    private static List<PageQuery.SortTerm> order(PageQuery pageQuery) {
        List<PageQuery.SortTerm> terms = pageQuery.sortTerms(SORTABLE_PROPERTIES);
        return terms.isEmpty() ? List.of(new PageQuery.SortTerm("materialCode", false)) : terms;
    }
}
