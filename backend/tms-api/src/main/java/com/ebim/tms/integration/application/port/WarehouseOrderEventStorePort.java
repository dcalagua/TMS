package com.ebim.tms.integration.application.port;

import com.ebim.tms.integration.domain.WarehouseOrderEvent;
import java.util.UUID;

/**
 * Where the warehouse's order events are recorded ({@code tms.warehouse_order_event}). Implemented in
 * {@code infrastructure} over the JPA repository, with the repository's method names.
 */
public interface WarehouseOrderEventStorePort {

    boolean existsByCompanyIdAndSourceSystemAndEventId(UUID companyId, String sourceSystem, String eventId);

    /** Inserts and flushes at once, so a duplicate surfaces at this call. */
    WarehouseOrderEvent saveAndFlush(WarehouseOrderEvent event);
}
