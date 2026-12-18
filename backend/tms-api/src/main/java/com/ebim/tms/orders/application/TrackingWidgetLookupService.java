package com.ebim.tms.orders.application;

import com.ebim.tms.orders.application.port.TrackingWidgetDirectoryPort;
import com.ebim.tms.orders.application.port.TrackingWidgetDirectoryPort.ResolvedWidget;
import com.ebim.tms.orders.domain.TrackingWidget;
import com.ebim.tms.orders.domain.WidgetOrigins;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.reference.TrackingLinkIssuerPort.IssuedLink;
import com.ebim.tms.shared.security.CommercialAccessGate;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.CompanyScopeLoader;
import com.ebim.tms.shared.security.TenantOperationGate;
import com.ebim.tms.shared.security.TmsSecurityProperties;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * The anonymous tracking widget lookup (V86, ADR-029 addendum 2), in the two steps of a tracking link read:
 *
 * <ol>
 *   <li><b>Resolve</b> - the widget key to {@code (widget, company)} through {@link TrackingWidgetDirectoryPort},
 *       the one statement on the owner connection; the embedding origin against the widget's list; the
 *       company's scope through {@link CompanyScopeLoader}.</li>
 *   <li><b>Look up and project</b> - under {@link PublicTrackingAuthentication}, after the commercial gate
 *       (ADR-017) and the tenant lifecycle (ADR-021: a suspended tenant accepts no write, and a lookup writes
 *       a link and may write a lockout): {@link TrackingWidgetLookupProcessor} finds the order and checks the
 *       digits, then {@link PublicTrackingProjector} builds the same view a tracking link shows.</li>
 * </ol>
 *
 * <p>Not {@code @Transactional}, for {@link PublicTrackingService}'s reason. Every refusal - malformed input,
 * unknown or disabled key, origin not on the list, inactive, suspended or withdrawn tenant, no such order,
 * wrong digits, locked order - is the same {@link ResourceNotFoundException} with the same sentence.
 */
@Service
public class TrackingWidgetLookupService {

    static final String NOT_FOUND = "No order matches that number and verification.";

    private static final int MAX_ORDER_NUMBER_LENGTH = 100;

    private final TrackingWidgetDirectoryPort directory;
    private final CompanyScopeLoader companyScopeLoader;
    private final ObjectProvider<CommercialAccessGate> commercialAccessGate;
    private final ObjectProvider<TenantOperationGate> tenantOperationGate;
    private final TrackingWidgetLookupProcessor processor;
    private final PublicTrackingProjector projector;
    private final TmsSecurityProperties securityProperties;

    public TrackingWidgetLookupService(TrackingWidgetDirectoryPort directory, CompanyScopeLoader companyScopeLoader,
            ObjectProvider<CommercialAccessGate> commercialAccessGate,
            ObjectProvider<TenantOperationGate> tenantOperationGate, TrackingWidgetLookupProcessor processor,
            PublicTrackingProjector projector, TmsSecurityProperties securityProperties) {
        this.directory = directory;
        this.companyScopeLoader = companyScopeLoader;
        this.commercialAccessGate = commercialAccessGate;
        this.tenantOperationGate = tenantOperationGate;
        this.processor = processor;
        this.projector = projector;
        this.securityProperties = securityProperties;
    }

    /**
     * @param requestOrigin the request's {@code Origin} header, or null
     */
    public PublicWidgetLookupView lookup(String widgetKey, PublicWidgetLookupRequest request, String requestOrigin) {
        if (!TrackingWidget.isWellFormedKey(widgetKey) || request == null || !wellFormed(request)) {
            throw notFound();
        }
        ResolvedWidget widget = directory.resolve(widgetKey).filter(ResolvedWidget::enabled)
                .orElseThrow(TrackingWidgetLookupService::notFound);
        if (!originAllowed(widget.allowedOrigins(), securityProperties.cors().allowedOrigins(), requestOrigin,
                request.embedOrigin())) {
            throw notFound();
        }
        CompanyScope scope = companyScopeLoader.loadActiveCompanyScope(widget.companyId())
                .orElseThrow(TrackingWidgetLookupService::notFound);
        CommercialAccessGate commercial = commercialAccessGate.getIfAvailable();
        Optional<PublicWidgetLookupView> found = PublicTrackingAuthentication.runAs(scope, () -> {
            if (commercial != null && !commercial.check(scope).allowed()) {
                return Optional.<PublicWidgetLookupView>empty();
            }
            if (suspended(scope)) {
                return Optional.<PublicWidgetLookupView>empty();
            }
            Optional<IssuedLink> issued = processor.lookup(scope, widget.widgetId(), request.orderNumber(),
                    request.verification().trim());
            if (issued.isEmpty()) {
                return Optional.<PublicWidgetLookupView>empty();
            }
            String path = issued.get().path();
            return projector.project(scope, issued.get().linkId())
                    .map(view -> new PublicWidgetLookupView(tokenOf(path), path, view));
        });
        return found.orElseThrow(TrackingWidgetLookupService::notFound);
    }

    private static boolean wellFormed(PublicWidgetLookupRequest request) {
        String number = request.orderNumber();
        String verification = request.verification();
        return number != null && !number.isBlank() && number.trim().length() <= MAX_ORDER_NUMBER_LENGTH
                && verification != null && verification.trim().matches("^[0-9]{4}$");
    }

    /**
     * The widget's origins are where its snippet may live (V86). Not a security boundary - a client outside a
     * browser can claim any origin - but a browser cannot lie about either value here, so a third-party site
     * cannot put a shipper's widget on its own pages.
     *
     * <ul>
     *   <li>Framed: the origin the widget page read from {@code location.ancestorOrigins} must be listed.</li>
     *   <li>Called directly by a page: its {@code Origin} must be listed, unless it is the TMS frontend itself
     *       (the {@code /w/<key>} page opened on its own, and the office's preview).</li>
     *   <li>No origin at all: not a browser page; allowed - everything else still applies.</li>
     * </ul>
     */
    static boolean originAllowed(List<String> allowed, List<String> frontendOrigins, String requestOrigin,
            String embedOrigin) {
        if (embedOrigin != null && !embedOrigin.isBlank()) {
            return WidgetOrigins.normalize(embedOrigin).filter(allowed::contains).isPresent();
        }
        if (requestOrigin != null && !requestOrigin.isBlank() && !"null".equals(requestOrigin)) {
            if (frontendOrigins.contains(requestOrigin.trim())) {
                return true;
            }
            return WidgetOrigins.normalize(requestOrigin).filter(allowed::contains).isPresent();
        }
        return true;
    }

    private boolean suspended(CompanyScope scope) {
        TenantOperationGate gate = tenantOperationGate.getIfAvailable();
        return gate != null && gate.currentSuspension(scope).isPresent();
    }

    private static String tokenOf(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException(NOT_FOUND);
    }
}
