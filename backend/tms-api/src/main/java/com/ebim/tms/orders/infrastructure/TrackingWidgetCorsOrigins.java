package com.ebim.tms.orders.infrastructure;

import com.ebim.tms.shared.security.WidgetCorsOrigins;
import java.util.List;
import org.springframework.stereotype.Component;

/** {@link WidgetCorsOrigins} over {@link TrackingWidgetDirectory}'s short-lived memory (V86). */
@Component
public class TrackingWidgetCorsOrigins implements WidgetCorsOrigins {

    private static final String KEY_SHAPE = "^wk_[A-Za-z0-9]{24}$";

    private final TrackingWidgetDirectory directory;

    public TrackingWidgetCorsOrigins(TrackingWidgetDirectory directory) {
        this.directory = directory;
    }

    @Override
    public List<String> allowedOrigins(String widgetKey) {
        if (widgetKey == null || !widgetKey.matches(KEY_SHAPE)) {
            return List.of();
        }
        return directory.resolveCached(widgetKey)
                .filter(TrackingWidgetDirectory.ResolvedWidget::enabled)
                .map(TrackingWidgetDirectory.ResolvedWidget::allowedOrigins)
                .orElse(List.of());
    }
}
