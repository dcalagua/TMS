package com.ebim.tms.orders.infrastructure;

import java.sql.Array;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The one cross-tenant read of the tracking widget (V86, ADR-029 addendum 2): widget key to
 * {@code (widget, company)} and the key's published configuration - whether it is on, and the origins it
 * may be embedded on.
 *
 * <p>Like {@link TrackingTokenDirectory}, it runs on the owner connection because an anonymous request has
 * no company yet. What it reads is public by nature - the key is printed in the shipper's page source, and
 * the origins are the shipper's own websites - and everything about an order is read afterwards, as
 * {@code tms_app} bound to the company returned here.
 *
 * <p>Answers are remembered for a short while (bounded, per instance): CORS asks on every preflight, and
 * a preflight is not rate limited. A change made in «Widget de seguimiento» therefore takes up to
 * {@link #TTL} to reach the CORS layer; the lookup itself re-reads the widget under RLS every time.
 */
@Repository
public class TrackingWidgetDirectory {

    static final Duration TTL = Duration.ofSeconds(30);
    static final int MAX_ENTRIES = 5_000;

    /** What a widget key names. {@code allowedOrigins} are already canonical (V86, {@code WidgetOrigins}). */
    public record ResolvedWidget(UUID widgetId, UUID companyId, boolean enabled, List<String> allowedOrigins) {

        public ResolvedWidget {
            allowedOrigins = List.copyOf(allowedOrigins);
        }
    }

    private record Cached(Optional<ResolvedWidget> value, long expiresAtMillis) {
    }

    private final JdbcClient jdbc;
    private final Clock clock;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    public TrackingWidgetDirectory(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Straight from the database - for the lookup, which must see the widget as it is now. */
    public Optional<ResolvedWidget> resolve(String widgetKey) {
        return jdbc.sql("""
                        SELECT id, company_id, enabled, allowed_origins
                          FROM tms.tracking_widget
                         WHERE widget_key = :widgetKey
                        """)
                .param("widgetKey", widgetKey)
                .query((rs, n) -> new ResolvedWidget(rs.getObject("id", UUID.class),
                        rs.getObject("company_id", UUID.class), rs.getBoolean("enabled"),
                        origins(rs.getArray("allowed_origins"))))
                .optional();
    }

    /** The same, remembered for {@link #TTL} - for CORS. */
    public Optional<ResolvedWidget> resolveCached(String widgetKey) {
        long now = clock.millis();
        Cached cached = cache.get(widgetKey);
        if (cached != null && cached.expiresAtMillis() > now) {
            return cached.value();
        }
        Optional<ResolvedWidget> fresh = resolve(widgetKey);
        if (cache.size() >= MAX_ENTRIES) {
            cache.entrySet().removeIf(entry -> entry.getValue().expiresAtMillis() <= now);
            if (cache.size() >= MAX_ENTRIES) {
                return fresh; // full of live entries: answer without remembering
            }
        }
        cache.put(widgetKey, new Cached(fresh, now + TTL.toMillis()));
        return fresh;
    }

    /** Forgets a key at once - called when the office changes or rotates it on this instance. */
    public void evict(String widgetKey) {
        if (widgetKey != null) {
            cache.remove(widgetKey);
        }
    }

    private static List<String> origins(Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        Object values = array.getArray();
        return values instanceof String[] strings ? List.of(strings) : List.of();
    }
}
