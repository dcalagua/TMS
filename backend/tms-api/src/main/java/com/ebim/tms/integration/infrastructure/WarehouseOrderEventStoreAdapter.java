package com.ebim.tms.integration.infrastructure;

import com.ebim.tms.integration.application.port.WarehouseOrderEventStorePort;
import com.ebim.tms.integration.domain.WarehouseOrderEvent;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link WarehouseOrderEventStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class WarehouseOrderEventStoreAdapter implements WarehouseOrderEventStorePort {

    private final WarehouseOrderEventRepository events;

    public WarehouseOrderEventStoreAdapter(WarehouseOrderEventRepository events) {
        this.events = events;
    }

    @Override
    public boolean existsByCompanyIdAndSourceSystemAndEventId(UUID companyId, String sourceSystem, String eventId) {
        return events.existsByCompanyIdAndSourceSystemAndEventId(companyId, sourceSystem, eventId);
    }

    @Override
    public WarehouseOrderEvent saveAndFlush(WarehouseOrderEvent event) {
        return events.saveAndFlush(event);
    }
}
