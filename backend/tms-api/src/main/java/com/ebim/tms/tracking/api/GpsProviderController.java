package com.ebim.tms.tracking.api;

import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.tracking.application.GpsConnectionRequest;
import com.ebim.tms.tracking.application.GpsConnectionSecretView;
import com.ebim.tms.tracking.application.GpsConnectionService;
import com.ebim.tms.tracking.application.GpsConnectionView;
import com.ebim.tms.tracking.application.GpsDeviceMappingRequest;
import com.ebim.tms.tracking.application.GpsDevicesView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * «Configuración › Proveedores GPS» (V85, ADR-007 addendum): a company's telematics vendor accounts.
 * {@code integration.client:read} to look, {@code integration.client:manage} to change - holding a
 * vendor credential is holding a machine credential. Credentials go in and never come out.
 */
@RestController
@RequestMapping("${tms.api.base-path}/gps-connections")
@Tag(name = "GPS providers", description = "Geotab, Wialon and generic webhook connections, and device -> vehicle mapping")
public class GpsProviderController {

    private static final String COMPANY = "Id of a company the caller is a member of";

    private final GpsConnectionService service;

    public GpsProviderController(GpsConnectionService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('integration.client:read')")
    @Operation(summary = "List this company's GPS connections with their last poll status")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public List<GpsConnectionView> list(CompanyScope scope) {
        return service.list(scope);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('integration.client:read')")
    @Operation(summary = "One GPS connection (never its credential)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public GpsConnectionView get(CompanyScope scope, @PathVariable UUID id) {
        return service.get(scope, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('integration.client:manage')")
    @Operation(summary = "Connect a GPS vendor account",
            description = "Geotab takes credentials {database, userName, password}; Wialon {token}; a generic "
                    + "webhook takes none and answers its signing secret - the only time it is ever shown. "
                    + "503 (feature-not-configured) when the deployment has no credential key.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public GpsConnectionSecretView create(CompanyScope scope, @Valid @RequestBody GpsConnectionRequest request) {
        return service.create(scope, request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('integration.client:manage')")
    @Operation(summary = "Edit a GPS connection",
            description = "Credentials are write-only: absent or empty keys keep the stored ones.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public GpsConnectionView update(CompanyScope scope, @PathVariable UUID id,
            @Valid @RequestBody GpsConnectionRequest request) {
        return service.update(scope, id, request);
    }

    @PostMapping("/{id}/rotate-secret")
    @PreAuthorize("hasAuthority('integration.client:manage')")
    @Operation(summary = "Issue a new signing secret for a generic webhook connection (shown once)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public GpsConnectionSecretView rotateSecret(CompanyScope scope, @PathVariable UUID id) {
        return service.rotateWebhookSecret(scope, id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('integration.client:manage')")
    @Operation(summary = "Remove a GPS connection and its device mapping",
            description = "Positions it already supplied stay; nothing new arrives from it.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public void delete(CompanyScope scope, @PathVariable UUID id) {
        service.delete(scope, id);
    }

    @PostMapping("/{id}/test")
    @PreAuthorize("hasAuthority('integration.client:manage')")
    @Operation(summary = "Probar conexión: ask the vendor for the account's devices",
            description = "Writes nothing. A vendor failure answers 200 with ok=false and the reason.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public GpsDevicesView test(CompanyScope scope, @PathVariable UUID id) {
        return service.test(scope, id);
    }

    @GetMapping("/{id}/devices")
    @PreAuthorize("hasAuthority('integration.client:read')")
    @Operation(summary = "The stored device -> vehicle mapping and the vehicles to choose from")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public GpsDevicesView devices(CompanyScope scope, @PathVariable UUID id) {
        return service.devices(scope, id);
    }

    @PutMapping("/{id}/devices")
    @PreAuthorize("hasAuthority('integration.client:manage')")
    @Operation(summary = "Replace the device -> vehicle mapping",
            description = "One device per vehicle per connection. Positions of an unmapped device are dropped.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public GpsDevicesView replaceDevices(CompanyScope scope, @PathVariable UUID id,
            @Valid @RequestBody GpsDeviceMappingRequest request) {
        return service.replaceMappings(scope, id, request);
    }
}
