package com.ebim.tms.planning.api;

import com.ebim.tms.planning.application.IncidentEvidenceService;
import com.ebim.tms.planning.application.IncidentEvidenceService.IncidentEvidenceView;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The office's side of an incident's video (V88, ADR-020 addendum): which videos the carrier attached
 * from the portal, and their bytes - authenticated, company-scoped, {@code attachment} and
 * {@code no-store}, like every other piece of evidence.
 */
@RestController
@RequestMapping("${tms.api.base-path}/planning/trips/{tripId}/exceptions/{exceptionId}/evidence")
@Tag(name = "Trip execution", description = "Stop execution, exceptions and the shipment timeline")
public class TripIncidentEvidenceController {

    private final IncidentEvidenceService evidence;

    public TripIncidentEvidenceController(IncidentEvidenceService evidence) {
        this.evidence = evidence;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('planning.trip:read')")
    @Operation(summary = "The videos attached to an incident of this trip")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public List<IncidentEvidenceView> list(CompanyScope scope, @PathVariable UUID tripId,
            @PathVariable UUID exceptionId) {
        return evidence.officeList(scope, tripId, exceptionId);
    }

    @GetMapping("/{evidenceId}/content")
    @PreAuthorize("hasAuthority('planning.trip:read')")
    @Operation(summary = "Download one video of an incident")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ResponseEntity<Resource> content(CompanyScope scope, @PathVariable UUID tripId,
            @PathVariable UUID exceptionId, @PathVariable UUID evidenceId) {
        return PortalTripController.asAttachment(evidence.officeDownload(scope, tripId, exceptionId, evidenceId));
    }
}
