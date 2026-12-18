package com.ebim.tms.orders.application;

import com.ebim.tms.orders.application.port.TrackingTokenDirectoryPort;
import com.ebim.tms.orders.domain.TrackingToken;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.security.CommercialAccessGate;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.CompanyScopeLoader;
import com.ebim.tms.shared.security.TenantOperationGate;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * The anonymous read of a customer tracking link (ADR-029 decision 3), in two steps on two connections:
 *
 * <ol>
 *   <li><b>Resolve</b> - the token's hash to {@code (link, company)} through {@link TrackingTokenDirectoryPort},
 *       the one statement on the owner connection; then the company's scope through
 *       {@link CompanyScopeLoader} (empty for an inactive company or organization).</li>
 *   <li><b>Project</b> - under {@link PublicTrackingAuthentication}, so {@link PublicTrackingProjector}'s
 *       transaction runs as {@code tms_app} bound to that company - after the commercial gate (ADR-017; a
 *       suspended contract serves no link), which reads the company from that same binding.</li>
 * </ol>
 *
 * <p>Deliberately <b>not</b> {@code @Transactional}: a transaction opened here would take its connection
 * before the scope is installed and keep the owner role for the whole read.
 *
 * <p>Every failure is the same {@link ResourceNotFoundException} with the same sentence (T6): a malformed
 * token, an unknown one, a revoked or expired link, an inactive tenant and a suspended contract are
 * indistinguishable to the caller.
 */
@Service
public class PublicTrackingService {

    static final String NOT_FOUND = "This tracking link does not exist or is no longer available.";

    private final TrackingTokenDirectoryPort directory;
    private final CompanyScopeLoader companyScopeLoader;
    private final ObjectProvider<CommercialAccessGate> commercialAccessGate;
    private final PublicTrackingProjector projector;
    private final ObjectProvider<TenantOperationGate> tenantOperationGate;

    public PublicTrackingService(TrackingTokenDirectoryPort directory, CompanyScopeLoader companyScopeLoader,
            ObjectProvider<CommercialAccessGate> commercialAccessGate, PublicTrackingProjector projector,
            ObjectProvider<TenantOperationGate> tenantOperationGate) {
        this.directory = directory;
        this.companyScopeLoader = companyScopeLoader;
        this.commercialAccessGate = commercialAccessGate;
        this.projector = projector;
        this.tenantOperationGate = tenantOperationGate;
    }

    public PublicTrackingView view(String rawToken) {
        ResolvedScope resolved = resolve(rawToken);
        CommercialAccessGate gate = commercialAccessGate.getIfAvailable();
        Optional<PublicTrackingView> view = PublicTrackingAuthentication.runAs(resolved.scope(), () -> {
            // Inside the scope: the gate reads "the current company" from the connection's tms.company_id,
            // exactly as it does for a signed-in request.
            if (gate != null && !gate.check(resolved.scope()).allowed()) {
                return Optional.<PublicTrackingView>empty();
            }
            Optional<PublicTrackingView> projected = projector.project(resolved.scope(), resolved.linkId());
            // A suspended tenant (ADR-021) still serves the read, but asks for nothing it could not accept.
            if (projected.isPresent() && projected.get().survey().available() && suspended(resolved.scope())) {
                return Optional.of(projected.get().withSurvey(PublicTrackingView.Survey.NONE));
            }
            return projected;
        });
        return view.orElseThrow(PublicTrackingService::notFound);
    }

    /**
     * The one anonymous write (V80, ADR-029 addendum): a rating for the link's order. The same two-step
     * resolution and the same gates as {@link #view}, plus the tenant lifecycle (ADR-021) - a suspended
     * tenant accepts no write, from anyone. Every refusal is the same 404 as a dead link (T6).
     */
    public PublicSurveyView submitSurvey(String rawToken, PublicSurveyRequest request) {
        ResolvedScope resolved = resolve(rawToken);
        CommercialAccessGate gate = commercialAccessGate.getIfAvailable();
        Optional<PublicSurveyView> written = PublicTrackingAuthentication.runAs(resolved.scope(), () -> {
            if (gate != null && !gate.check(resolved.scope()).allowed()) {
                return Optional.<PublicSurveyView>empty();
            }
            if (suspended(resolved.scope())) {
                return Optional.<PublicSurveyView>empty();
            }
            return projector.submitSurvey(resolved.scope(), resolved.linkId(), request);
        });
        return written.orElseThrow(PublicTrackingService::notFound);
    }

    /**
     * The «Constancia de entrega» PDF of the link's order (V93, ADR-041 section 3). A read, with the read's
     * gates: the commercial one (ADR-017) and none for suspension (ADR-021 keeps reads open). Every refusal
     * - and "not handed over yet" - is the same 404 as a dead link.
     */
    public PublicTrackingProjector.ReceiptFile receipt(String rawToken) {
        ResolvedScope resolved = resolve(rawToken);
        CommercialAccessGate gate = commercialAccessGate.getIfAvailable();
        Optional<PublicTrackingProjector.ReceiptFile> file = PublicTrackingAuthentication.runAs(resolved.scope(), () -> {
            if (gate != null && !gate.check(resolved.scope()).allowed()) {
                return Optional.<PublicTrackingProjector.ReceiptFile>empty();
            }
            return projector.receipt(resolved.scope(), resolved.linkId());
        });
        return file.orElseThrow(PublicTrackingService::notFound);
    }

    private record ResolvedScope(CompanyScope scope, java.util.UUID linkId) {
    }

    private ResolvedScope resolve(String rawToken) {
        if (!TrackingToken.isWellFormed(rawToken)) {
            throw notFound();
        }
        TrackingTokenDirectoryPort.ResolvedLink resolved = directory.resolve(TrackingToken.hashOf(rawToken))
                .orElseThrow(PublicTrackingService::notFound);
        CompanyScope scope = companyScopeLoader.loadActiveCompanyScope(resolved.companyId())
                .orElseThrow(PublicTrackingService::notFound);
        return new ResolvedScope(scope, resolved.linkId());
    }

    private boolean suspended(CompanyScope scope) {
        TenantOperationGate gate = tenantOperationGate.getIfAvailable();
        return gate != null && gate.currentSuspension(scope).isPresent();
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException(NOT_FOUND);
    }
}
