package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.ExternalDispatchOrder;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Where external dispatches' orders are kept ({@code tms.external_dispatch_order}). Implemented in {@code
 * infrastructure} over the JPA repository; the method names are the repository's on purpose, so the query
 * each one runs is obvious from the call site.
 */
public interface ExternalDispatchOrderStorePort {

    List<ExternalDispatchOrder> findByCompanyIdAndExternalDispatchIdIn(UUID companyId,
            Collection<UUID> dispatchIds);

    void flush();

    ExternalDispatchOrder save(ExternalDispatchOrder entity);
}
