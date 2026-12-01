package com.ebim.tms.planning.api;

import com.ebim.tms.planning.application.OriginShipmentNumberingService;
import com.ebim.tms.planning.application.OriginShipmentNumberingService.OriginShipmentNumberingRequest;
import com.ebim.tms.planning.application.OriginShipmentNumberingService.OriginShipmentNumberingView;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Shipment numbering per origin (V94, ADR-042), edited from «Maestros › Orígenes». Master-data
 * permissions: the prefix is configured with the origin it belongs to.
 */
@RestController
@RequestMapping("${tms.api.base-path}/planning/origin-shipment-numbering")
@Tag(name = "Origin shipment numbering", description = "Per-origin shipment prefixes and counters")
public class OriginShipmentNumberingController {

    private final OriginShipmentNumberingService service;

    public OriginShipmentNumberingController(OriginShipmentNumberingService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('masterdata.location:read')")
    @Operation(summary = "List the origins that number their shipments with their own prefix")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public List<OriginShipmentNumberingView> list(CompanyScope scope) {
        return service.list(scope);
    }

    @PutMapping("/{originId}")
    @PreAuthorize("hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Set an origin's shipment prefix; its counter carries on")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public OriginShipmentNumberingView set(CompanyScope scope, @PathVariable UUID originId,
            @Valid @RequestBody OriginShipmentNumberingRequest request) {
        return service.set(scope, originId, request);
    }
}
