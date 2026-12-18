package com.ebim.tms.orders.application.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Resolves a public widget key to its widget and tenant (ADR-029 addendum 2). Implemented in {@code infrastructure}
 * over JDBC.
 */
public interface TrackingWidgetDirectoryPort {

    /** What a widget key names. {@code allowedOrigins} are already canonical (V86, {@code WidgetOrigins}). */
    record ResolvedWidget(UUID widgetId, UUID companyId, boolean enabled, List<String> allowedOrigins) {

        public ResolvedWidget {
            allowedOrigins = List.copyOf(allowedOrigins);
        }
    }

    /** Straight from the database - for the lookup, which must see the widget as it is now. */
    Optional<ResolvedWidget> resolve(String widgetKey);

    /** Forgets a key at once - called when the office changes or rotates it on this instance. */
    void evict(String widgetKey);
}
