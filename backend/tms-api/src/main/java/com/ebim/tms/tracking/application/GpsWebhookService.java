package com.ebim.tms.tracking.application;

import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.CompanyScopeLoader;
import com.ebim.tms.shared.security.MachineCredentialException;
import com.ebim.tms.tracking.domain.GpsProvider;
import com.ebim.tms.tracking.domain.GpsProviderConnection;
import com.ebim.tms.tracking.domain.GpsWebhookSignature;
import com.ebim.tms.tracking.infrastructure.GpsProviderConnectionRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * The generic GPS webhook: {@code POST /integration/v1/gps/{connectionId}/positions} (V85,
 * {@code docs/integrations/GPS_PROVIDERS_V1.md}). For the vendors that push - Sitrack, Wisetrack,
 * Tracktec, Drivetech, a customer's middleware - and that TMS will not write an adapter for each of.
 *
 * <h2>Authentication is the connection</h2>
 *
 * <p>The URL names the connection; the {@code X-TMS-Signature} header proves the sender holds that
 * connection's secret (HMAC-SHA-256 over {@code "<t>.<body>"}, within the replay tolerance). The tenant
 * is the connection's company - never anything in the body. An unknown connection, a disabled one, a
 * non-webhook one, a wrong signature and a stale timestamp all get the same 401: a caller probing ids
 * learns nothing from the difference.
 *
 * <p>{@link #authenticate} runs before any company is bound, on the owner connection, because finding
 * the company is its purpose; it reads one row by primary key and checks the signature at once.
 */
@Service
public class GpsWebhookService {

    static final String REQUESTS_METRIC = "tms.gps.webhook.requests";

    private static final Logger log = LoggerFactory.getLogger(GpsWebhookService.class);
    private static final String REJECTION = "The GPS webhook signature is missing or invalid.";
    /** {@code last_received_at} is a "is anything arriving" signal; once a minute is enough. */
    private static final Duration RECEIVED_RESOLUTION = Duration.ofMinutes(1);

    private final GpsProviderConnectionRepository connections;
    private final GpsCredentials credentials;
    private final GpsPositionRelay relay;
    private final CompanyScopeLoader companyScopeLoader;
    private final GpsProperties properties;
    private final ObjectMapper json;
    private final MeterRegistry meterRegistry;
    private final Clock clock;

    @SuppressWarnings("java:S107")
    public GpsWebhookService(GpsProviderConnectionRepository connections, GpsCredentials credentials,
            GpsPositionRelay relay, CompanyScopeLoader companyScopeLoader, GpsProperties properties,
            ObjectMapper json, MeterRegistry meterRegistry, Clock clock) {
        this.connections = connections;
        this.credentials = credentials;
        this.relay = relay;
        this.companyScopeLoader = companyScopeLoader;
        this.properties = properties;
        this.json = json;
        this.meterRegistry = meterRegistry;
        this.clock = clock;
    }

    /** Who is calling: the connection and the company it belongs to. */
    public record Caller(UUID connectionId, CompanyScope scope) {
    }

    /**
     * @throws MachineCredentialException (401) for every reason a push is not authentic
     */
    public Caller authenticate(UUID connectionId, String signatureHeader, byte[] body) {
        Optional<GpsProviderConnection> found = connectionId == null ? Optional.empty()
                : connections.findWebhookTargetById(connectionId);
        if (found.isEmpty() || found.get().provider() != GpsProvider.GENERIC_WEBHOOK || !found.get().enabled()
                || !found.get().hasCredential()) {
            return refuse("unknown, disabled or non-webhook connection " + connectionId);
        }
        GpsProviderConnection connection = found.get();
        String secret;
        try {
            secret = credentials.open(connection).get("secret");
        } catch (RuntimeException unreadable) {
            log.error("GPS webhook {}: the stored secret cannot be opened (key changed?)", connectionId, unreadable);
            return refuse("unreadable secret");
        }
        long now = clock.instant().getEpochSecond();
        if (secret == null || !GpsWebhookSignature.verify(secret, signatureHeader, body, now,
                properties.webhook().tolerance().toSeconds())) {
            return refuse("bad signature for connection " + connectionId);
        }
        Optional<CompanyScope> scope = companyScopeLoader.loadActiveCompanyScope(connection.companyId());
        if (scope.isEmpty()) {
            return refuse("inactive company for connection " + connectionId);
        }
        return new Caller(connectionId, scope.get());
    }

    /**
     * Parses the push with the connection's mapping and relays it. Runs bound to the connection's
     * company (RLS applies); the caller has already been through the tenant suspension filter.
     */
    @Transactional
    public GpsRelayResult ingest(Caller caller, byte[] body) {
        GpsProviderConnection connection = connections.findByIdAndCompanyId(caller.connectionId(),
                caller.scope().companyId()).orElseThrow(() -> new ResourceNotFoundException("Not found."));
        GpsFieldMapping mapping = GpsFieldMapping.fromJson(connection.fieldMapping(), json);
        GpsFieldMapping.Parsed parsed;
        try {
            parsed = mapping.parse(body, json, properties.webhook().maxPositions());
        } catch (RuntimeException refused) {
            count("INVALID");
            throw refused;
        }
        GpsRelayResult relayed = relay.relay(caller.scope(), connection, parsed.fixes(), true);

        List<GpsRelayResult.ItemError> errors = new ArrayList<>(parsed.errors());
        for (GpsRelayResult.ItemError error : relayed.errors()) {
            errors.add(new GpsRelayResult.ItemError(parsed.itemIndexes().get(error.index()), error.reason()));
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (connection.lastReceivedAt() == null || connection.lastReceivedAt().plus(RECEIVED_RESOLUTION).isBefore(now)) {
            connection.markReceived(now);
        }
        count("ACCEPTED");
        return new GpsRelayResult(parsed.items(), relayed.recorded(), relayed.duplicates(), relayed.thinned(),
                relayed.stale(), relayed.invalid() + (parsed.items() - parsed.fixes().size()), relayed.unknownDevices(),
                relayed.unmappedDevices(), relayed.notOnRoad(), List.copyOf(errors));
    }

    private Caller refuse(String reason) {
        log.info("GPS webhook refused: {}", reason);
        count("UNAUTHENTICATED");
        throw new MachineCredentialException(REJECTION);
    }

    private void count(String outcome) {
        Counter.builder(REQUESTS_METRIC).tag("outcome", outcome).register(meterRegistry).increment();
    }
}
