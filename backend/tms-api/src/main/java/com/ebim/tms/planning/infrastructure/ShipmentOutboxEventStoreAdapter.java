package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.port.ShipmentOutboxEventStorePort;
import com.ebim.tms.planning.domain.ShipmentOutboxEvent;
import org.springframework.stereotype.Component;

/** {@link ShipmentOutboxEventStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class ShipmentOutboxEventStoreAdapter implements ShipmentOutboxEventStorePort {

    private final ShipmentOutboxEventRepository events;

    public ShipmentOutboxEventStoreAdapter(ShipmentOutboxEventRepository events) {
        this.events = events;
    }

    @Override
    public ShipmentOutboxEvent saveAndFlush(ShipmentOutboxEvent entity) {
        return events.saveAndFlush(entity);
    }
}
