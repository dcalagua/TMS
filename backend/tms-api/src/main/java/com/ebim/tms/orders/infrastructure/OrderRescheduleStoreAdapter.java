package com.ebim.tms.orders.infrastructure;

import com.ebim.tms.orders.application.port.OrderRescheduleStorePort;
import com.ebim.tms.orders.domain.OrderReschedule;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link OrderRescheduleStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class OrderRescheduleStoreAdapter implements OrderRescheduleStorePort {

    private final OrderRescheduleRepository reschedules;

    public OrderRescheduleStoreAdapter(OrderRescheduleRepository reschedules) {
        this.reschedules = reschedules;
    }

    @Override
    public List<OrderReschedule> findByOrderIdAndCompanyIdOrderByCreatedAtDesc(UUID orderId, UUID companyId) {
        return reschedules.findByOrderIdAndCompanyIdOrderByCreatedAtDesc(orderId, companyId);
    }

    @Override
    public OrderReschedule saveAndFlush(OrderReschedule entity) {
        return reschedules.saveAndFlush(entity);
    }
}
