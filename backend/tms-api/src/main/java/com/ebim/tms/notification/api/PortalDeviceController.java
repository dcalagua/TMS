package com.ebim.tms.notification.api;

import com.ebim.tms.notification.application.PushDeviceService;
import com.ebim.tms.notification.application.PushDeviceService.PushDeviceView;
import com.ebim.tms.notification.application.PushDeviceService.RegisterCommand;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The driver app's phone registration for push (V88, ADR-039). Carrier users only; {@code portal.trip:read}
 * - every carrier user holds it - because registering a phone is part of reading one's trips, not a new
 * capability. Both routes are company-scoped, so a suspended tenant (ADR-021) answers 423 here too and the
 * app simply retries on its next start.
 */
@RestController
@RequestMapping("${tms.api.base-path}/portal/devices")
@Tag(name = "Carrier portal", description = "Trips assigned to my carrier and the delivery of their documents")
public class PortalDeviceController {

    private final PushDeviceService devices;

    public PortalDeviceController(PushDeviceService devices) {
        this.devices = devices;
    }

    /**
     * Registers this phone's FCM registration token, or refreshes it: idempotent on the token. Called on
     * every app start and whenever FCM rotates the token. The answer never carries the token.
     */
    @PostMapping
    @PreAuthorize("hasAuthority('portal.trip:read')")
    @Operation(summary = "Register (or refresh) this phone for push notifications")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public PushDeviceView register(CompanyScope scope, @RequestBody DeviceRegistrationRequest request) {
        return devices.register(scope, new RegisterCommand(request.platform(), request.registrationToken(),
                request.appVersion()));
    }

    /** Logout: this phone stops receiving pushes for this user. Repeating it answers 204 again. */
    @DeleteMapping("/{deviceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('portal.trip:read')")
    @Operation(summary = "Unregister this phone from push notifications (logout)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public void unregister(CompanyScope scope, @PathVariable UUID deviceId) {
        devices.unregister(scope, deviceId);
    }

    /**
     * @param platform {@code ANDROID} (the native driver app) or {@code WEB} (reserved; Web Push for the PWA
     *     is not implemented)
     * @param registrationToken the FCM registration token - sensitive, never echoed
     * @param appVersion the app's version name, for support
     */
    public record DeviceRegistrationRequest(String platform, String registrationToken, String appVersion) {

        @Override
        public String toString() {
            return "DeviceRegistrationRequest[platform=" + platform + ", appVersion=" + appVersion + "]";
        }
    }
}
