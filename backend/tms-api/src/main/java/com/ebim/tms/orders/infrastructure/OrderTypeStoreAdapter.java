package com.ebim.tms.orders.infrastructure;

import com.ebim.tms.orders.application.port.OrderTypeStorePort;
import com.ebim.tms.orders.domain.OrderType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link OrderTypeStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class OrderTypeStoreAdapter implements OrderTypeStorePort {

    private final OrderTypeRepository types;

    public OrderTypeStoreAdapter(OrderTypeRepository types) {
        this.types = types;
    }

    @Override
    public boolean existsByCompanyIdAndCode(UUID companyId, String code) {
        return types.existsByCompanyIdAndCode(companyId, code);
    }

    @Override
    public boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id) {
        return types.existsByCompanyIdAndCodeAndIdNot(companyId, code, id);
    }

    @Override
    public Optional<OrderType> findByCompanyIdAndCode(UUID companyId, String code) {
        return types.findByCompanyIdAndCode(companyId, code);
    }

    @Override
    public List<OrderType> findByCompanyIdAndIdIn(UUID companyId, Collection<UUID> ids) {
        return types.findByCompanyIdAndIdIn(companyId, ids);
    }

    @Override
    public List<OrderType> findByCompanyIdOrderByCodeAsc(UUID companyId) {
        return types.findByCompanyIdOrderByCodeAsc(companyId);
    }

    @Override
    public Optional<OrderType> findByIdAndCompanyId(UUID id, UUID companyId) {
        return types.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public OrderType saveAndFlush(OrderType entity) {
        return types.saveAndFlush(entity);
    }
}
