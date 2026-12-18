package com.ebim.tms.notification.application;

import com.ebim.tms.notification.application.port.PushDeviceStorePort;
import com.ebim.tms.notification.application.port.PushDeviceStorePort.DeviceRow;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.security.CompanyScope;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The phones a carrier user registered for push (V88, ADR-039): {@code POST /portal/devices} and
 * {@code DELETE /portal/devices/{id}}.
 *
 * <p><b>Idempotent on the token.</b> The app registers on every start and whenever FCM rotates its token;
 * the same token by the same user refreshes the one row. The same token by another user of the company -
 * a phone handed to the next shift - revokes the previous registration ({@code REPLACED}) so the old
 * user's trips stop ringing on it.
 *
 * <p><b>The token is sensitive.</b> It addresses one phone. It is stored, used by the worker, and never
 * returned, logged or put in an error message; {@link PushDeviceView} carries none of it.
 */
@Service
public class PushDeviceService {

    static final int MAX_TOKEN = 4096;
    static final int MAX_APP_VERSION = 40;
    static final Set<String> PLATFORMS = Set.of("ANDROID", "WEB");

    /** A registered phone as its owner sees it. No token, no hash. */
    public record PushDeviceView(UUID id, String platform, String appVersion, OffsetDateTime lastSeenAt,
            OffsetDateTime createdAt) {
    }

    /** What the app sends. */
    public record RegisterCommand(String platform, String registrationToken, String appVersion) {

        @Override
        public String toString() {
            return "RegisterCommand[platform=" + platform + ", appVersion=" + appVersion + "]";
        }
    }

    private final PushDeviceStorePort devices;
    private final AuditActorProvider actors;
    private final Clock clock;

    public PushDeviceService(PushDeviceStorePort devices, AuditActorProvider actors, Clock clock) {
        this.devices = devices;
        this.actors = actors;
        this.clock = clock;
    }

    @Transactional
    public PushDeviceView register(CompanyScope scope, RegisterCommand command) {
        UUID carrierId = requireCarrier(scope);
        UUID me = actors.requireAppUserId();
        String platform = command == null || command.platform() == null ? ""
                : command.platform().trim().toUpperCase(Locale.ROOT);
        if (!PLATFORMS.contains(platform)) {
            throw new InvalidRequestException("platform must be ANDROID or WEB.");
        }
        String token = command.registrationToken() == null ? "" : command.registrationToken().trim();
        if (token.isEmpty() || token.length() > MAX_TOKEN) {
            throw new InvalidRequestException("registrationToken is required (at most " + MAX_TOKEN + " characters).");
        }
        String appVersion = command.appVersion() == null || command.appVersion().isBlank() ? null
                : command.appVersion().trim();
        if (appVersion != null && appVersion.length() > MAX_APP_VERSION) {
            throw new InvalidRequestException("appVersion must be at most " + MAX_APP_VERSION + " characters.");
        }
        String hash = sha256(token);
        OffsetDateTime now = now();

        Optional<DeviceRow> live = devices.findLiveByTokenHash(scope.companyId(), hash);
        if (live.isPresent()) {
            DeviceRow row = live.get();
            if (row.appUserId().equals(me) && carrierId.equals(row.carrierId())) {
                devices.refresh(scope.companyId(), row.id(), platform, appVersion, now);
                return view(scope, row.id());
            }
            devices.revoke(scope.companyId(), row.id(), "REPLACED", now);
        }
        try {
            UUID id = devices.insert(scope.companyId(), me, carrierId, platform, token, hash, appVersion, now);
            return view(scope, id);
        } catch (DataIntegrityViolationException taken) {
            // uq_push_device_live_token: the token is live for a row this session cannot see - another
            // carrier's user of this company on the same phone, who never logged out.
            throw new ConflictException("This phone is still registered for another carrier. Log out there first.");
        }
    }

    /** Logout: the phone stops ringing for this user. Repeating it is answered the same way. */
    @Transactional
    public void unregister(CompanyScope scope, UUID deviceId) {
        requireCarrier(scope);
        UUID me = actors.requireAppUserId();
        DeviceRow row = devices.find(scope.companyId(), deviceId)
                .filter(device -> device.appUserId().equals(me))
                .orElseThrow(() -> new ResourceNotFoundException("Device not found."));
        if (row.revokedAt() == null) {
            devices.revoke(scope.companyId(), row.id(), "LOGOUT", now());
        }
    }

    private PushDeviceView view(CompanyScope scope, UUID id) {
        DeviceRow row = devices.find(scope.companyId(), id)
                .orElseThrow(() -> new IllegalStateException("the device just written is not there"));
        return new PushDeviceView(row.id(), row.platform(), row.appVersion(), row.lastSeenAt(), row.createdAt());
    }

    private static UUID requireCarrier(CompanyScope scope) {
        if (!scope.isCarrierScoped()) {
            throw new AccessDeniedException("Only a carrier user registers a phone for driver push.");
        }
        return scope.carrierId();
    }

    static String sha256(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable in this JVM", impossible);
        }
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
