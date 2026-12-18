package com.ebim.tms.orders.infrastructure;

import com.ebim.tms.orders.application.port.TrackingWidgetStorePort;
import com.ebim.tms.orders.domain.TrackingWidget;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link TrackingWidgetStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class TrackingWidgetStoreAdapter implements TrackingWidgetStorePort {

    private final TrackingWidgetRepository widgets;

    public TrackingWidgetStoreAdapter(TrackingWidgetRepository widgets) {
        this.widgets = widgets;
    }

    @Override
    public Optional<TrackingWidget> findByCompanyId(UUID companyId) {
        return widgets.findByCompanyId(companyId);
    }

    @Override
    public Optional<TrackingWidget> findByIdAndCompanyId(UUID id, UUID companyId) {
        return widgets.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public TrackingWidget saveAndFlush(TrackingWidget entity) {
        return widgets.saveAndFlush(entity);
    }
}
