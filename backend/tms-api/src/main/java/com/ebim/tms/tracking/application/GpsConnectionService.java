package com.ebim.tms.tracking.application;

import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.reference.VehicleCapacityReference;
import com.ebim.tms.shared.reference.VehicleLookupPort;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.tracking.application.port.GpsConnectionStorePort;
import com.ebim.tms.tracking.application.port.GpsDeviceMappingStorePort;
import com.ebim.tms.tracking.application.port.GpsEndpointPolicyPort;
import com.ebim.tms.tracking.application.port.GpsProviderClient;
import com.ebim.tms.tracking.application.port.GpsProviderClient.Device;
import com.ebim.tms.tracking.domain.GpsDeviceMapping;
import com.ebim.tms.tracking.domain.GpsDeviceMatcher;
import com.ebim.tms.tracking.domain.GpsProvider;
import com.ebim.tms.tracking.domain.GpsProviderConnection;
import com.ebim.tms.tracking.domain.GpsProviderException;
import com.ebim.tms.tracking.domain.GpsWebhookSignature;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * «Proveedores GPS»: a company's telematics vendor accounts and their device -> vehicle mapping (V85,
 * ADR-007 addendum). Governed by {@code integration.client:read|manage} - connecting a vendor account is
 * holding a machine credential, the decision those two permissions already stand for.
 *
 * <p>Credentials are write-only. A request may carry them; no view returns them, the audit trail
 * records that they changed and never what they are, and the one secret TMS itself generates (a
 * generic webhook's signing secret) is returned once, by the call that creates or rotates it.
 */
@Service
public class GpsConnectionService {

    private static final Pattern SLUG = Pattern.compile("^[a-z0-9][a-z0-9._-]{1,63}$");

    /** Labels that belong to other position sources: a vendor must not pass for the driver's phone. */
    private static final Set<String> RESERVED_SLUGS = Set.of("carrier-portal", "carrier-app", "demo-simulator", "none");

    private static final int DEFAULT_POLL_INTERVAL = 60;

    private final GpsConnectionStorePort connections;
    private final GpsDeviceMappingStorePort mappings;
    private final GpsCredentials credentials;
    private final GpsEndpointPolicyPort endpointPolicy;
    private final Map<GpsProvider, GpsProviderClient> clients;
    private final VehicleLookupPort vehicles;
    private final AuditActorProvider auditActorProvider;
    private final AuditRecorder auditRecorder;
    private final GpsProperties properties;
    private final ObjectMapper json;
    private final Clock clock;

    @SuppressWarnings("java:S107")
    public GpsConnectionService(GpsConnectionStorePort connections, GpsDeviceMappingStorePort mappings,
            GpsCredentials credentials, GpsEndpointPolicyPort endpointPolicy, List<GpsProviderClient> clients,
            VehicleLookupPort vehicles, AuditActorProvider auditActorProvider, AuditRecorder auditRecorder,
            GpsProperties properties, ObjectMapper json, Clock clock) {
        this.connections = connections;
        this.mappings = mappings;
        this.credentials = credentials;
        this.endpointPolicy = endpointPolicy;
        this.clients = new EnumMap<>(GpsProvider.class);
        clients.forEach(client -> this.clients.put(client.provider(), client));
        this.vehicles = vehicles;
        this.auditActorProvider = auditActorProvider;
        this.auditRecorder = auditRecorder;
        this.properties = properties;
        this.json = json;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<GpsConnectionView> list(CompanyScope scope) {
        return connections.findByCompanyIdOrderByDisplayNameAsc(scope.companyId()).stream()
                .map(connection -> view(scope, connection)).toList();
    }

    @Transactional(readOnly = true)
    public GpsConnectionView get(CompanyScope scope, UUID id) {
        return view(scope, find(scope, id));
    }

    @Transactional
    public GpsConnectionSecretView create(CompanyScope scope, GpsConnectionRequest request) {
        credentials.requireConfigured();
        GpsProvider provider = provider(request.provider());
        String name = request.displayName().trim();
        if (connections.existsByCompanyIdAndDisplayNameIgnoreCase(scope.companyId(), name)) {
            throw new ConflictException("A GPS connection named '" + name + "' already exists in this company.");
        }
        UUID actorId = auditActorProvider.requireAppUserId();
        String endpoint = provider.polled() ? endpointPolicy.require(request.endpointUrl(), provider) : null;
        Map<String, String> secrets = new LinkedHashMap<>();
        String webhookSecret = null;
        switch (provider) {
            case GEOTAB -> secrets.putAll(requireKeys(request.credentials(), "database", "userName", "password"));
            case WIALON -> secrets.putAll(requireKeys(request.credentials(), "token"));
            case GENERIC_WEBHOOK -> {
                webhookSecret = GpsWebhookSignature.newSecret();
                secrets.put("secret", webhookSecret);
            }
        }
        GpsProviderConnection connection = new GpsProviderConnection(scope.companyId(), provider, name,
                slug(request.sourceSlug(), provider), endpoint, accountLabel(request.accountLabel(), provider, secrets),
                mappingJson(provider, request.fieldMapping()), interval(request.pollIntervalSeconds()), actorId);
        if (Boolean.FALSE.equals(request.enabled())) {
            connection.edit(connection.displayName(), connection.sourceSlug(), connection.endpointUrl(),
                    connection.accountLabel(), connection.fieldMapping(), connection.pollIntervalSeconds(), false,
                    actorId);
        }
        connection.replaceCredential(credentials.seal(secrets), hint(provider, secrets), OffsetDateTime.now(clock),
                actorId);
        GpsProviderConnection saved = connections.saveAndFlush(connection);
        auditRecorder.record(scope, AuditAggregateType.GPS_PROVIDER_CONNECTION, saved.id(), AuditAction.CREATE,
                Map.of("name", saved.displayName(), "provider", provider.name(), "source", saved.sourceSlug()));
        return GpsConnectionSecretView.of(view(scope, saved), webhookSecret);
    }

    @Transactional
    public GpsConnectionView update(CompanyScope scope, UUID id, GpsConnectionRequest request) {
        GpsProviderConnection connection = find(scope, id);
        GpsProvider provider = connection.provider();
        if (request.provider() != null && !request.provider().isBlank()
                && !provider.name().equalsIgnoreCase(request.provider().trim())) {
            throw new InvalidRequestException("The provider of a connection cannot change; create a new one.");
        }
        String name = request.displayName().trim();
        if (connections.existsByCompanyIdAndDisplayNameIgnoreCaseAndIdNot(scope.companyId(), name, id)) {
            throw new ConflictException("A GPS connection named '" + name + "' already exists in this company.");
        }
        UUID actorId = auditActorProvider.requireAppUserId();
        String endpoint = provider.polled() ? endpointPolicy.require(request.endpointUrl(), provider) : null;
        // Security review 2026-11-30, NS-07: the stored credential is write-only, but the next test or poll
        // sends it to whatever server the connection names. Pointing a connection somewhere else therefore
        // takes the secret again - otherwise anyone who may edit it could have a colleague's token delivered
        // to a host of their choosing.
        boolean endpointChanged = provider.polled() && !Objects.equals(endpoint, connection.endpointUrl());
        if (endpointChanged && connection.hasCredential() && !reentersSecret(provider, request.credentials())) {
            throw new InvalidRequestException("Changing the server of a connection requires entering its "
                    + (provider == GpsProvider.GEOTAB ? "password" : "token") + " again.");
        }

        boolean credentialChanged = false;
        Map<String, String> secrets = null;
        if (provider.polled() && hasAny(request.credentials())) {
            credentials.requireConfigured();
            secrets = new LinkedHashMap<>(credentials.open(connection));
            for (Map.Entry<String, String> entry : request.credentials().entrySet()) {
                if (entry.getValue() != null && !entry.getValue().isBlank() && allowedKey(provider, entry.getKey())) {
                    secrets.put(entry.getKey(), entry.getValue().trim());
                }
            }
            if (provider == GpsProvider.GEOTAB) {
                requireKeys(secrets, "database", "userName", "password");
            } else {
                requireKeys(secrets, "token");
            }
            credentialChanged = true;
        }
        String label = request.accountLabel() != null && !request.accountLabel().isBlank()
                ? request.accountLabel().trim()
                : secrets != null ? accountLabel(null, provider, secrets) : connection.accountLabel();
        connection.edit(name, slug(request.sourceSlug(), provider), endpoint, label,
                mappingJson(provider, request.fieldMapping()), interval(request.pollIntervalSeconds()),
                request.enabled() == null || request.enabled(), actorId);
        if (credentialChanged) {
            connection.replaceCredential(credentials.seal(secrets), hint(provider, secrets), OffsetDateTime.now(clock),
                    actorId);
        }
        GpsProviderConnection saved = connections.saveAndFlush(connection);
        auditRecorder.record(scope, AuditAggregateType.GPS_PROVIDER_CONNECTION, saved.id(), AuditAction.UPDATE,
                Map.of("name", saved.displayName(), "enabled", String.valueOf(saved.enabled()),
                        "credentialChanged", String.valueOf(credentialChanged),
                        "endpointChanged", String.valueOf(endpointChanged)));
        if (credentialChanged) {
            auditRecorder.record(scope, AuditAggregateType.GPS_PROVIDER_CONNECTION, saved.id(),
                    AuditAction.CREDENTIAL_ROTATE, Map.of("name", saved.displayName()));
        }
        return view(scope, saved);
    }

    /** Whether the request carries the secret part of the vendor credential (NS-07). */
    static boolean reentersSecret(GpsProvider provider, Map<String, String> given) {
        if (given == null) {
            return false;
        }
        String secret = given.get(provider == GpsProvider.GEOTAB ? "password" : "token");
        return secret != null && !secret.isBlank();
    }

    /** A generic webhook's new signing secret, shown once. The old one stops working at once. */
    @Transactional
    public GpsConnectionSecretView rotateWebhookSecret(CompanyScope scope, UUID id) {
        credentials.requireConfigured();
        GpsProviderConnection connection = find(scope, id);
        if (connection.provider() != GpsProvider.GENERIC_WEBHOOK) {
            throw new InvalidRequestException("Only a generic webhook connection has a signing secret; change a "
                    + "vendor credential by editing the connection.");
        }
        UUID actorId = auditActorProvider.requireAppUserId();
        String secret = GpsWebhookSignature.newSecret();
        connection.replaceCredential(credentials.seal(Map.of("secret", secret)), GpsWebhookSignature.hint(secret),
                OffsetDateTime.now(clock), actorId);
        GpsProviderConnection saved = connections.saveAndFlush(connection);
        auditRecorder.record(scope, AuditAggregateType.GPS_PROVIDER_CONNECTION, saved.id(),
                AuditAction.CREDENTIAL_ROTATE, Map.of("name", saved.displayName()));
        return GpsConnectionSecretView.of(view(scope, saved), secret);
    }

    /** Removes the connection and its mappings. Positions it already supplied stay, labelled with its slug. */
    @Transactional
    public void delete(CompanyScope scope, UUID id) {
        GpsProviderConnection connection = find(scope, id);
        auditActorProvider.requireAppUserId();
        auditRecorder.record(scope, AuditAggregateType.GPS_PROVIDER_CONNECTION, connection.id(),
                AuditAction.CREDENTIAL_REVOKE, Map.of("name", connection.displayName(),
                        "provider", connection.provider().name()));
        mappings.deleteAll(mappings.findByConnectionIdAndCompanyIdOrderByExternalDeviceIdAsc(id, scope.companyId()));
        mappings.flush();
        connections.delete(connection);
    }

    /** The stored device list and the vehicles to map to, without asking the vendor. */
    @Transactional(readOnly = true)
    public GpsDevicesView devices(CompanyScope scope, UUID id) {
        GpsProviderConnection connection = find(scope, id);
        return merge(scope, connection, List.of(), true, null, null);
    }

    /**
     * «Probar conexión»: asks the vendor for the account's devices with the stored credential, and
     * answers them beside the mapping and a suggested vehicle each. Writes nothing. A vendor failure is
     * an answer ({@code ok=false}), not an error status: the screen shows why.
     */
    public GpsDevicesView test(CompanyScope scope, UUID id) {
        GpsProviderConnection connection = find(scope, id);
        if (!connection.provider().polled()) {
            return merge(scope, connection, List.of(), true, null, null);
        }
        GpsProviderClient client = clients.get(connection.provider());
        try {
            List<Device> found = client.listDevices(credentials.account(connection));
            return merge(scope, connection, found, true, null, null);
        } catch (GpsProviderException failure) {
            return merge(scope, connection, List.of(), false, failure.kind(), failure.getMessage());
        } catch (InvalidRequestException refused) {
            return merge(scope, connection, List.of(), false, GpsProviderException.Kind.UNAVAILABLE,
                    refused.getMessage());
        }
    }

    /** Replaces the whole device list. A vehicle maps to at most one device per connection. */
    @Transactional
    public GpsDevicesView replaceMappings(CompanyScope scope, UUID id, GpsDeviceMappingRequest request) {
        GpsProviderConnection connection = find(scope, id);
        UUID actorId = auditActorProvider.requireAppUserId();
        Map<String, GpsDeviceMappingRequest.Item> wanted = new LinkedHashMap<>();
        Set<UUID> vehicleIds = new HashSet<>();
        for (GpsDeviceMappingRequest.Item item : request.devices()) {
            String device = item.externalDeviceId().trim();
            if (wanted.put(device, item) != null) {
                throw new InvalidRequestException("Device '" + device + "' appears twice.");
            }
            if (item.vehicleId() != null && !vehicleIds.add(item.vehicleId())) {
                throw new InvalidRequestException("A vehicle can be mapped to one device per connection.");
            }
        }
        if (!vehicleIds.isEmpty()) {
            Map<UUID, VehicleCapacityReference> found = vehicles.findAllInCompany(vehicleIds, scope.companyId());
            if (!found.keySet().containsAll(vehicleIds)) {
                throw new InvalidRequestException("One or more vehicles do not exist in this company.");
            }
        }

        List<GpsDeviceMapping> stored = mappings.findByConnectionIdAndCompanyIdOrderByExternalDeviceIdAsc(id,
                scope.companyId());
        List<GpsDeviceMapping> removed = stored.stream().filter(m -> !wanted.containsKey(m.externalDeviceId())).toList();
        mappings.deleteAll(removed);
        // Clear first, assign second: swapping two trucks between two devices would otherwise trip the
        // one-device-per-vehicle index half-way through the flush.
        List<GpsDeviceMapping> kept = stored.stream().filter(m -> wanted.containsKey(m.externalDeviceId())).toList();
        kept.forEach(mapping -> mapping.assign(null, null, actorId));
        mappings.flush();
        Set<String> existing = new HashSet<>();
        for (GpsDeviceMapping mapping : kept) {
            GpsDeviceMappingRequest.Item item = wanted.get(mapping.externalDeviceId());
            mapping.assign(blankToNull(item.externalDeviceName()), item.vehicleId(), actorId);
            existing.add(mapping.externalDeviceId());
        }
        List<GpsDeviceMapping> added = new ArrayList<>();
        wanted.forEach((device, item) -> {
            if (!existing.contains(device)) {
                added.add(new GpsDeviceMapping(scope.companyId(), id, device, blankToNull(item.externalDeviceName()),
                        item.vehicleId(), actorId));
            }
        });
        mappings.saveAll(added);
        mappings.flush();
        auditRecorder.record(scope, AuditAggregateType.GPS_PROVIDER_CONNECTION, id, AuditAction.UPDATE,
                Map.of("name", connection.displayName(), "devices", String.valueOf(wanted.size()),
                        "mapped", String.valueOf(vehicleIds.size())));
        return merge(scope, connection, List.of(), true, null, null);
    }

    // -------------------------------------------------------------------------------------------

    private GpsDevicesView merge(CompanyScope scope, GpsProviderConnection connection, List<Device> fromVendor,
            boolean ok, GpsProviderException.Kind errorKind, String error) {
        List<VehicleCapacityReference> fleet = vehicles.findActiveInCompany(scope.companyId());
        List<GpsDeviceMatcher.Candidate> candidates = fleet.stream()
                .map(v -> new GpsDeviceMatcher.Candidate(v.id(), v.code(), v.licensePlate())).toList();
        Map<String, GpsDeviceMapping> stored = new LinkedHashMap<>();
        mappings.findByConnectionIdAndCompanyIdOrderByExternalDeviceIdAsc(connection.id(), scope.companyId())
                .forEach(mapping -> stored.put(mapping.externalDeviceId(), mapping));

        List<GpsDevicesView.Device> devices = new ArrayList<>();
        Set<String> listed = new HashSet<>();
        for (Device device : fromVendor) {
            if (!listed.add(device.externalId())) {
                continue;
            }
            GpsDeviceMapping mapping = stored.get(device.externalId());
            UUID vehicleId = mapping == null ? null : mapping.vehicleId();
            devices.add(new GpsDevicesView.Device(device.externalId(), device.name(), device.licensePlate(), vehicleId,
                    vehicleId == null ? GpsDeviceMatcher.suggest(device.name(), device.licensePlate(), candidates) : null,
                    true));
        }
        boolean webhook = !connection.provider().polled();
        for (GpsDeviceMapping mapping : stored.values()) {
            if (listed.add(mapping.externalDeviceId())) {
                String name = mapping.externalDeviceName() != null ? mapping.externalDeviceName()
                        : mapping.externalDeviceId();
                devices.add(new GpsDevicesView.Device(mapping.externalDeviceId(), mapping.externalDeviceName(), null,
                        mapping.vehicleId(),
                        mapping.vehicleId() == null ? GpsDeviceMatcher.suggest(name, null, candidates) : null,
                        webhook));
            }
        }
        List<GpsDevicesView.VehicleOption> options = fleet.stream()
                .map(v -> new GpsDevicesView.VehicleOption(v.id(), v.code(), v.licensePlate())).toList();
        return new GpsDevicesView(ok, errorKind, error, devices, options);
    }

    private GpsConnectionView view(CompanyScope scope, GpsProviderConnection connection) {
        long mapped = connection.id() == null ? 0
                : mappings.countByConnectionIdAndCompanyIdAndVehicleIdIsNotNull(connection.id(), scope.companyId());
        Map<String, String> mapping = connection.provider().polled() ? null
                : GpsFieldMapping.fromJson(connection.fieldMapping(), json).toMap();
        return GpsConnectionView.of(connection, mapping, mapped, properties.polling().enabled());
    }

    private GpsProviderConnection find(CompanyScope scope, UUID id) {
        return connections.findByIdAndCompanyId(id, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("GPS connection " + id + " was not found."));
    }

    private static GpsProvider provider(String value) {
        if (value == null || value.isBlank()) {
            throw new InvalidRequestException("provider is required: GEOTAB, WIALON or GENERIC_WEBHOOK.");
        }
        try {
            return GpsProvider.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new InvalidRequestException("provider must be GEOTAB, WIALON or GENERIC_WEBHOOK.");
        }
    }

    private static String slug(String requested, GpsProvider provider) {
        if (requested == null || requested.isBlank()) {
            return provider.defaultSlug();
        }
        String slug = requested.trim().toLowerCase(Locale.ROOT);
        if (!SLUG.matcher(slug).matches()) {
            throw new InvalidRequestException("sourceSlug must be 2 to 64 lowercase letters, digits, '.', '_' or '-'.");
        }
        if (RESERVED_SLUGS.contains(slug)) {
            throw new InvalidRequestException("sourceSlug '" + slug + "' is reserved for another position source.");
        }
        return slug;
    }

    private static int interval(Integer requested) {
        int value = requested == null ? DEFAULT_POLL_INTERVAL : requested;
        if (value < GpsProperties.MIN_POLL_INTERVAL_SECONDS || value > GpsProperties.MAX_POLL_INTERVAL_SECONDS) {
            throw new InvalidRequestException("pollIntervalSeconds must be between "
                    + GpsProperties.MIN_POLL_INTERVAL_SECONDS + " and " + GpsProperties.MAX_POLL_INTERVAL_SECONDS + ".");
        }
        return value;
    }

    private String mappingJson(GpsProvider provider, Map<String, String> requested) {
        if (provider != GpsProvider.GENERIC_WEBHOOK || requested == null || requested.isEmpty()) {
            return null;
        }
        return json.writeValueAsString(GpsFieldMapping.of(requested).toMap());
    }

    private static Map<String, String> requireKeys(Map<String, String> given, String... keys) {
        Map<String, String> secrets = new LinkedHashMap<>();
        for (String key : keys) {
            String value = given == null ? null : given.get(key);
            if (value == null || value.isBlank()) {
                throw new InvalidRequestException("credentials." + key + " is required for this provider.");
            }
            if (value.length() > 500) {
                throw new InvalidRequestException("credentials." + key + " is too long.");
            }
            secrets.put(key, value.trim());
        }
        return secrets;
    }

    private static boolean allowedKey(GpsProvider provider, String key) {
        return switch (provider) {
            case GEOTAB -> Set.of("database", "userName", "password").contains(key);
            case WIALON -> "token".equals(key);
            case GENERIC_WEBHOOK -> false;
        };
    }

    private static boolean hasAny(Map<String, String> values) {
        return values != null && values.values().stream().anyMatch(value -> value != null && !value.isBlank());
    }

    private static String accountLabel(String requested, GpsProvider provider, Map<String, String> secrets) {
        if (requested != null && !requested.isBlank()) {
            return requested.trim();
        }
        if (provider == GpsProvider.GEOTAB) {
            String label = secrets.get("database") + " · " + secrets.get("userName");
            return label.length() > 120 ? label.substring(0, 120) : label;
        }
        return null;
    }

    /** Four characters of a machine-generated secret; nothing of a person's password. */
    private static String hint(GpsProvider provider, Map<String, String> secrets) {
        return switch (provider) {
            case GEOTAB -> null;
            case WIALON -> {
                String token = secrets.get("token");
                yield token.length() >= 12 ? token.substring(token.length() - 4) : null;
            }
            case GENERIC_WEBHOOK -> GpsWebhookSignature.hint(secrets.get("secret"));
        };
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
