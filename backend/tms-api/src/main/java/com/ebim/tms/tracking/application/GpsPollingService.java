package com.ebim.tms.tracking.application;

import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.CompanyScopeLoader;
import com.ebim.tms.shared.security.SystemJobAuthentication;
import com.ebim.tms.shared.security.TenantOperationGate;
import com.ebim.tms.tracking.application.port.GpsConnectionStorePort;
import com.ebim.tms.tracking.application.port.GpsPollClaimsPort;
import com.ebim.tms.tracking.application.port.GpsPollClaimsPort.Claim;
import com.ebim.tms.tracking.application.port.GpsPollClaimsPort.Verdict;
import com.ebim.tms.tracking.application.port.GpsProviderClient;
import com.ebim.tms.tracking.application.port.GpsProviderClient.Fix;
import com.ebim.tms.tracking.domain.GpsPollStatus;
import com.ebim.tms.tracking.domain.GpsProvider;
import com.ebim.tms.tracking.domain.GpsProviderConnection;
import com.ebim.tms.tracking.domain.GpsProviderException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Polls the GPS vendors that do not push - Geotab and Wialon - for every company that connected one
 * (V85, ADR-007 addendum). Off unless {@code tms.gps.polling.enabled}: a poll spends the customer's
 * vendor API quota, which is a decision, not a default.
 *
 * <h2>One pass</h2>
 *
 * <ol>
 *   <li>Claim the due connections across tenants ({@link GpsPollClaimsPort#claimDue}: {@code SKIP LOCKED},
 *       next poll scheduled and a lease taken in the same statement, so instances never double-poll).</li>
 *   <li>Per connection: load its company; a company suspended under ADR-021 is skipped
 *       ({@code SKIPPED_SUSPENDED}) - positions are a write, and a suspended tenant takes none.</li>
 *   <li>Call the vendor outside any transaction, as the connection's company.</li>
 *   <li>Relay what came back through the intake ({@link GpsPositionRelay}, strict sampling; only
 *       vehicles on a trip {@code IN_TRANSIT}).</li>
 *   <li>Record the outcome. Failures in a row open a circuit ({@code failures-to-open}, {@code open-for});
 *       the connection then rests and the screen says why. A rate-limited vendor is left alone for
 *       its {@code Retry-After} or {@code rate-limit-backoff}.</li>
 * </ol>
 *
 * <p>A position never moves a lifecycle (ADR-007); a failed poll costs a map and no business fact.
 */
@Service
public class GpsPollingService {

    static final String POLLS_METRIC = "tms.gps.polls";
    static final String POLL_TIMER = "tms.gps.poll.duration";
    static final String ACTOR_LABEL = "system:gps-poller";

    private static final Logger log = LoggerFactory.getLogger(GpsPollingService.class);
    /** The overlap a cursor keeps, so a point the vendor indexed a little late is still asked for. */
    private static final Duration CURSOR_OVERLAP = Duration.ofSeconds(30);

    private final GpsPollClaimsPort claims;
    private final GpsConnectionStorePort connections;
    private final GpsCredentials credentials;
    private final GpsPositionRelay relay;
    private final Map<GpsProvider, GpsProviderClient> clients;
    private final CompanyScopeLoader companyScopeLoader;
    private final ObjectProvider<TenantOperationGate> tenantGate;
    private final GpsProperties properties;
    private final MeterRegistry meterRegistry;
    private final Clock clock;

    @SuppressWarnings("java:S107")
    public GpsPollingService(GpsPollClaimsPort claims, GpsConnectionStorePort connections,
            GpsCredentials credentials, GpsPositionRelay relay, List<GpsProviderClient> clients,
            CompanyScopeLoader companyScopeLoader, ObjectProvider<TenantOperationGate> tenantGate,
            GpsProperties properties, MeterRegistry meterRegistry, Clock clock) {
        this.claims = claims;
        this.connections = connections;
        this.credentials = credentials;
        this.relay = relay;
        this.clients = new EnumMap<>(GpsProvider.class);
        clients.forEach(client -> this.clients.put(client.provider(), client));
        this.companyScopeLoader = companyScopeLoader;
        this.tenantGate = tenantGate;
        this.properties = properties;
        this.meterRegistry = meterRegistry;
        this.clock = clock;
        log.info("GPS polling is {} (tick {}s, batch {}, circuit after {} failures for {}m).",
                properties.polling().enabled() ? "ON" : "OFF", properties.polling().tick().toSeconds(),
                properties.polling().batchSize(), properties.polling().failuresToOpen(),
                properties.polling().openFor().toMinutes());
    }

    /** One pass. Returns how many connections were polled (claimed and attempted). */
    public int pollDue() {
        if (!properties.polling().enabled()) {
            return 0;
        }
        List<Claim> due = claims.claimDue(properties.polling().batchSize(), properties.polling().lease());
        for (Claim claim : due) {
            try {
                pollOne(claim);
            } catch (RuntimeException unexpected) {
                // One tenant's bad day must not stop the others' polls.
                log.error("GPS poll of connection {} failed unexpectedly", claim.connectionId(), unexpected);
                complete(claim, GpsPollStatus.FAILED, "Unexpected error: " + unexpected.getClass().getSimpleName(),
                        null, Verdict.FAILURE, null, null);
            }
        }
        return due.size();
    }

    void pollOne(Claim claim) {
        Optional<CompanyScope> scope = companyScopeLoader.loadActiveCompanyScope(claim.companyId());
        if (scope.isEmpty()) {
            complete(claim, GpsPollStatus.SKIPPED_SUSPENDED, "The company is not active.", null, Verdict.NEUTRAL,
                    null, null);
            return;
        }
        TenantOperationGate gate = tenantGate.getIfAvailable();
        if (gate != null && gate.currentSuspension(scope.get()).isPresent()) {
            complete(claim, GpsPollStatus.SKIPPED_SUSPENDED,
                    "The organization is suspended (ADR-021); no positions are taken.", null, Verdict.NEUTRAL,
                    null, null);
            return;
        }
        Timer.Sample sample = Timer.start(meterRegistry);
        try {
            SystemJobAuthentication.runAs(scope.get(), ACTOR_LABEL, () -> {
                poll(claim, scope.get());
                return null;
            });
        } finally {
            sample.stop(Timer.builder(POLL_TIMER).tag("provider", claim.provider().name()).register(meterRegistry));
        }
    }

    private void poll(Claim claim, CompanyScope scope) {
        Optional<GpsProviderConnection> found = connections.findByIdAndCompanyId(claim.connectionId(),
                claim.companyId());
        if (found.isEmpty() || !found.get().enabled()) {
            return;
        }
        GpsProviderConnection connection = found.get();
        GpsProviderClient client = clients.get(connection.provider());
        if (client == null) {
            complete(claim, GpsPollStatus.FAILED, "No adapter for " + connection.provider() + ".", null,
                    Verdict.FAILURE, null, null);
            return;
        }
        OffsetDateTime started = OffsetDateTime.now(clock);
        OffsetDateTime oldest = started.minus(properties.polling().maxBackfill());
        OffsetDateTime since = connection.pollCursor() == null || connection.pollCursor().isBefore(oldest)
                ? oldest : connection.pollCursor();
        try {
            List<Fix> fixes = client.fetchPositions(credentials.account(connection), since);
            GpsRelayResult result = relay.relay(scope, connection, fixes, false);
            complete(claim, GpsPollStatus.OK, null, result.recorded(), Verdict.SUCCESS, null,
                    started.minus(CURSOR_OVERLAP));
        } catch (GpsProviderException failure) {
            GpsPollStatus status = switch (failure.kind()) {
                case AUTH -> GpsPollStatus.AUTH_FAILED;
                case RATE_LIMITED -> GpsPollStatus.RATE_LIMITED;
                case UNAVAILABLE -> GpsPollStatus.FAILED;
            };
            OffsetDateTime next = null;
            if (failure.kind() == GpsProviderException.Kind.RATE_LIMITED) {
                Duration wait = failure.retryAfter() != null
                        && failure.retryAfter().compareTo(properties.polling().rateLimitBackoff()) > 0
                        ? failure.retryAfter() : properties.polling().rateLimitBackoff();
                next = OffsetDateTime.now(clock).plus(wait);
            }
            complete(claim, status, failure.getMessage(), null, Verdict.FAILURE, next, null);
        } catch (IllegalStateException unreadable) {
            // The credential cannot be opened (the deployment key changed): an administrator re-enters it.
            complete(claim, GpsPollStatus.AUTH_FAILED, "The stored credential cannot be read; enter it again.", null,
                    Verdict.FAILURE, null, null);
        } catch (com.ebim.tms.shared.api.InvalidRequestException refused) {
            complete(claim, GpsPollStatus.FAILED, refused.getMessage(), null, Verdict.FAILURE, null, null);
        }
    }

    private void complete(Claim claim, GpsPollStatus status, String error, Integer positions, Verdict verdict,
            OffsetDateTime nextPollAt, OffsetDateTime cursor) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        claims.complete(claim, now, status, error, positions, verdict, properties.polling().failuresToOpen(),
                now.plus(properties.polling().openFor()), nextPollAt, cursor);
        Counter.builder(POLLS_METRIC).tag("provider", claim.provider().name()).tag("outcome", status.name())
                .register(meterRegistry).increment();
        if (verdict == Verdict.FAILURE) {
            log.warn("GPS poll of connection {} ({}): {} - {}", claim.connectionId(), claim.provider(), status, error);
        }
    }
}
