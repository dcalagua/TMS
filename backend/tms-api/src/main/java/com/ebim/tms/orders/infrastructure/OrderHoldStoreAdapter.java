package com.ebim.tms.orders.infrastructure;

import com.ebim.tms.orders.application.port.OrderHoldStorePort;
import com.ebim.tms.orders.domain.OrderHold;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link OrderHoldStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class OrderHoldStoreAdapter implements OrderHoldStorePort {

    private final OrderHoldRepository holds;

    public OrderHoldStoreAdapter(OrderHoldRepository holds) {
        this.holds = holds;
    }

    @Override
    public boolean existsActiveBlocking(UUID orderId, UUID companyId) {
        return holds.existsActiveBlocking(orderId, companyId);
    }

    @Override
    public List<ActiveBlockingHold> findActiveBlocking(Collection<UUID> orderIds, UUID companyId) {
        return holds.findActiveBlocking(orderIds, companyId);
    }

    @Override
    public List<OrderHold> findActiveForOrders(Collection<UUID> orderIds, UUID companyId) {
        return holds.findActiveForOrders(orderIds, companyId);
    }

    @Override
    public List<OrderHold> findActiveWithReasonCode(UUID orderId, String reasonCode, UUID companyId) {
        return holds.findActiveWithReasonCode(orderId, reasonCode, companyId);
    }

    @Override
    public Optional<OrderHold> findByIdAndOrderIdAndCompanyId(UUID id, UUID orderId, UUID companyId) {
        return holds.findByIdAndOrderIdAndCompanyId(id, orderId, companyId);
    }

    @Override
    public List<OrderHold> findByOrderIdAndCompanyIdOrderByCreatedAtDesc(UUID orderId, UUID companyId) {
        return holds.findByOrderIdAndCompanyIdOrderByCreatedAtDesc(orderId, companyId);
    }

    @Override
    public OrderHold saveAndFlush(OrderHold entity) {
        return holds.saveAndFlush(entity);
    }
}
