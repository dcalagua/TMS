package com.ebim.tms.orders.infrastructure;

import com.ebim.tms.orders.application.port.OrderImportBatchStorePort;
import com.ebim.tms.orders.domain.OrderImportBatch;
import org.springframework.stereotype.Component;

/** {@link OrderImportBatchStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class OrderImportBatchStoreAdapter implements OrderImportBatchStorePort {

    private final OrderImportBatchRepository batches;

    public OrderImportBatchStoreAdapter(OrderImportBatchRepository batches) {
        this.batches = batches;
    }

    @Override
    public OrderImportBatch save(OrderImportBatch entity) {
        return batches.save(entity);
    }
}
