package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.port.ExternalDispatchOrderStorePort;
import com.ebim.tms.planning.domain.ExternalDispatchOrder;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link ExternalDispatchOrderStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class ExternalDispatchOrderStoreAdapter implements ExternalDispatchOrderStorePort {

    private final ExternalDispatchOrderRepository orders;

    public ExternalDispatchOrderStoreAdapter(ExternalDispatchOrderRepository orders) {
        this.orders = orders;
    }

    @Override
    public List<ExternalDispatchOrder> findByCompanyIdAndExternalDispatchIdIn(UUID companyId,
            Collection<UUID> dispatchIds) {
        return orders.findByCompanyIdAndExternalDispatchIdIn(companyId, dispatchIds);
    }

    @Override
    public void flush() {
        orders.flush();
    }

    @Override
    public ExternalDispatchOrder save(ExternalDispatchOrder entity) {
        return orders.save(entity);
    }
}
