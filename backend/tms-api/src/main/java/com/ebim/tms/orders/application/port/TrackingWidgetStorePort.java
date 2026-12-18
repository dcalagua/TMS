package com.ebim.tms.orders.application.port;

import com.ebim.tms.orders.domain.TrackingWidget;
import java.util.Optional;
import java.util.UUID;

/**
 * Where tracking widgets are kept ({@code tms.tracking_widget}). Implemented in {@code infrastructure}
 * over the JPA repository; the method names are the repository's on purpose, so the query each one runs is
 * obvious from the call site.
 */
public interface TrackingWidgetStorePort {

    Optional<TrackingWidget> findByCompanyId(UUID companyId);

    Optional<TrackingWidget> findByIdAndCompanyId(UUID id, UUID companyId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    TrackingWidget saveAndFlush(TrackingWidget entity);
}
