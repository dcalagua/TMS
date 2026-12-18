package com.ebim.tms.orders.infrastructure;

import com.ebim.tms.orders.application.port.TransportOrderLineStorePort;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link TransportOrderLineStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class TransportOrderLineStoreAdapter implements TransportOrderLineStorePort {

    private final TransportOrderLineRepository lines;

    public TransportOrderLineStoreAdapter(TransportOrderLineRepository lines) {
        this.lines = lines;
    }

    @Override
    public List<OrderLineCount> countByOrderIds(Collection<UUID> orderIds) {
        return lines.countByOrderIds(orderIds);
    }
}
