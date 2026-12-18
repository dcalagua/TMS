package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.port.OrderDeliveryStorePort;
import com.ebim.tms.planning.domain.OrderDelivery;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link OrderDeliveryStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class OrderDeliveryStoreAdapter implements OrderDeliveryStorePort {

    private final OrderDeliveryRepository deliveries;

    public OrderDeliveryStoreAdapter(OrderDeliveryRepository deliveries) {
        this.deliveries = deliveries;
    }

    @Override
    public List<DeliveryDailyCount> countDailyByResultForRange(UUID companyId, LocalDate from, LocalDate to) {
        return deliveries.countDailyByResultForRange(companyId, from, to);
    }

    @Override
    public List<OrderDelivery> findByCompanyIdAndOrderIdIn(UUID companyId, Collection<UUID> orderIds) {
        return deliveries.findByCompanyIdAndOrderIdIn(companyId, orderIds);
    }

    @Override
    public List<OrderDelivery> findByCompanyIdAndTripId(UUID companyId, UUID tripId) {
        return deliveries.findByCompanyIdAndTripId(companyId, tripId);
    }

    @Override
    public Optional<OrderDelivery> findByCompanyIdAndTripStopIdAndOrderId(UUID companyId, UUID tripStopId,
            UUID orderId) {
        return deliveries.findByCompanyIdAndTripStopIdAndOrderId(companyId, tripStopId, orderId);
    }

    @Override
    public Optional<OrderDelivery> findByIdAndCompanyId(UUID id, UUID companyId) {
        return deliveries.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public OrderDelivery saveAndFlush(OrderDelivery entity) {
        return deliveries.saveAndFlush(entity);
    }
}
