package com.ebim.tms.masterdata.infrastructure;

import com.ebim.tms.masterdata.application.RouteFilter;
import com.ebim.tms.masterdata.application.port.RouteStorePort;
import com.ebim.tms.masterdata.domain.Route;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link RouteStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class RouteStoreAdapter implements RouteStorePort {

    private final RouteRepository routes;

    public RouteStoreAdapter(RouteRepository routes) {
        this.routes = routes;
    }

    @Override
    public boolean existsByCompanyIdAndCode(UUID companyId, String code) {
        return routes.existsByCompanyIdAndCode(companyId, code);
    }

    @Override
    public boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id) {
        return routes.existsByCompanyIdAndCodeAndIdNot(companyId, code, id);
    }

    @Override
    public Optional<Route> findByIdAndCompanyId(UUID id, UUID companyId) {
        return routes.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public Route save(Route entity) {
        return routes.save(entity);
    }

    @Override
    public Route saveAndFlush(Route entity) {
        return routes.saveAndFlush(entity);
    }

    @Override
    public PageResponse<Route> findPage(UUID companyId, RouteFilter filter, List<SortTerm> order, int page,
            int size) {
        var specification = RouteSpecifications.matching(companyId, filter.code(), filter.name(), filter.originId(),
                filter.zoneId(), filter.active());
        return SpringDataPages.response(routes.findAll(specification, SpringDataPages.request(page, size, order)),
                page, size);
    }
}
