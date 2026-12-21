package com.ebim.tms.orders.application;

import com.ebim.tms.orders.application.port.TrackingWidgetDirectoryPort;
import com.ebim.tms.orders.application.port.TrackingWidgetStorePort;
import com.ebim.tms.orders.domain.TrackingWidget;
import com.ebim.tms.orders.domain.WidgetOrigins;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.security.CompanyScope;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * «Widget de seguimiento», the office side (V86, ADR-029 addendum 2): switch the widget on, say where it may
 * be embedded and in which colour, and rotate its key. One widget per company, created on the first save.
 */
@Service
@EnableConfigurationProperties(TrackingWidgetProperties.class)
public class TrackingWidgetService {

    private static final String COLOR = "^#[0-9A-Fa-f]{6}$";

    /**
     * The widget as the settings screen shows it. {@code configured=false}: never saved - no key yet.
     */
    @DeclaredNullability
    public record TrackingWidgetView(boolean configured, boolean enabled, @Nullable String widgetKey,
            List<String> allowedOrigins, String themeColor, @Nullable Long version,
            @Nullable OffsetDateTime updatedAt) {

        static TrackingWidgetView of(TrackingWidget widget) {
            return new TrackingWidgetView(true, widget.enabled(), widget.widgetKey(), widget.allowedOrigins(),
                    widget.themeColor(), widget.version(), widget.updatedAt());
        }

        static TrackingWidgetView unconfigured() {
            return new TrackingWidgetView(false, false, null, List.of(), TrackingWidget.DEFAULT_THEME_COLOR, null, null);
        }
    }

    /** The whole widget, as the settings card saves it. */
    public record TrackingWidgetRequest(@NotNull Boolean enabled,
            @Size(max = TrackingWidget.MAX_ORIGINS) List<String> allowedOrigins, String themeColor, Long version) {
    }

    private final TrackingWidgetStorePort widgets;
    private final TrackingWidgetDirectoryPort directory;
    private final AuditActorProvider actors;
    private final Clock clock;

    public TrackingWidgetService(TrackingWidgetStorePort widgets, TrackingWidgetDirectoryPort directory,
            AuditActorProvider actors, Clock clock) {
        this.widgets = widgets;
        this.directory = directory;
        this.actors = actors;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public TrackingWidgetView view(CompanyScope scope) {
        return widgets.findByCompanyId(scope.companyId()).map(TrackingWidgetView::of)
                .orElseGet(TrackingWidgetView::unconfigured);
    }

    @Transactional
    public TrackingWidgetView save(CompanyScope scope, TrackingWidgetRequest request) {
        List<String> origins = normalizeOrigins(request.allowedOrigins());
        String color = request.themeColor() == null || request.themeColor().isBlank()
                ? TrackingWidget.DEFAULT_THEME_COLOR : request.themeColor().trim();
        if (!color.matches(COLOR)) {
            throw new InvalidRequestException("The colour must be #RRGGBB, e.g. #1565C0.");
        }
        OffsetDateTime now = now();
        var actorId = actors.requireAppUserId();
        Optional<TrackingWidget> existing = widgets.findByCompanyId(scope.companyId());
        if (existing.isPresent() && request.version() != null && request.version() != existing.get().version()) {
            throw stale();
        }
        TrackingWidget widget = existing.orElseGet(() -> TrackingWidget.create(scope.companyId(), actorId, now));
        widget.configure(Boolean.TRUE.equals(request.enabled()), origins, color, actorId, now);
        try {
            TrackingWidget saved = widgets.saveAndFlush(widget);
            directory.evict(saved.widgetKey());
            return TrackingWidgetView.of(saved);
        } catch (ObjectOptimisticLockingFailureException raced) {
            throw stale();
        }
    }

    /** A new key; every snippet with the old one stops working (after the CORS cache's half-minute). */
    @Transactional
    public TrackingWidgetView rotateKey(CompanyScope scope) {
        TrackingWidget widget = widgets.findByCompanyId(scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("The tracking widget has not been set up yet."));
        String previous = widget.widgetKey();
        widget.rotateKey(actors.requireAppUserId(), now());
        try {
            TrackingWidget saved = widgets.saveAndFlush(widget);
            directory.evict(previous);
            return TrackingWidgetView.of(saved);
        } catch (ObjectOptimisticLockingFailureException raced) {
            throw stale();
        }
    }

    static List<String> normalizeOrigins(List<String> requested) {
        if (requested == null) {
            return List.of();
        }
        LinkedHashSet<String> origins = new LinkedHashSet<>();
        List<String> invalid = new ArrayList<>();
        for (String raw : requested) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            WidgetOrigins.normalize(raw).ifPresentOrElse(origins::add, () -> invalid.add(raw.trim()));
        }
        if (!invalid.isEmpty()) {
            throw new InvalidRequestException("These are not website origins the widget can be embedded on: "
                    + String.join(", ", invalid) + ". Use https://your-site.com (no path, no *); "
                    + "http is accepted only for localhost.");
        }
        if (origins.size() > TrackingWidget.MAX_ORIGINS) {
            throw new InvalidRequestException("At most " + TrackingWidget.MAX_ORIGINS + " origins.");
        }
        return List.copyOf(origins);
    }

    private static ConflictException stale() {
        return new ConflictException("This was changed by someone else since it was loaded. Reload and try again.");
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
