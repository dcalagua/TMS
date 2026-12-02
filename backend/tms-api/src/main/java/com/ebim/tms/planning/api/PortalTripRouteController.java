package com.ebim.tms.planning.api;

import com.ebim.tms.planning.application.DriverStopSequenceService;
import com.ebim.tms.planning.application.PortalRouteView;
import com.ebim.tms.planning.application.StopReorderResultView;
import com.ebim.tms.planning.application.StopSequencePreviewView;
import com.ebim.tms.planning.application.StopSequenceRequest;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The driver's route on a map and the order of their pending stops (ADR-045). Same carrier boundary as
 * every portal door ({@code PortalTripService.visibleTrip}: a driver reaches only their own trips, one 404
 * for everything else). Reordering is online-only: it needs the server's preview and the trip version.
 */
@RestController
@RequestMapping("${tms.api.base-path}/portal/trips")
@Tag(name = "Carrier portal", description = "Trips assigned to my carrier and the delivery of their documents")
public class PortalTripRouteController {

    private final DriverStopSequenceService service;

    public PortalTripRouteController(DriverStopSequenceService service) {
        this.service = service;
    }

    @GetMapping("/{tripId}/route")
    @PreAuthorize("hasAuthority('portal.trip:read')")
    @Operation(summary = "My trip on a map: origin, stops, ETAs, legs, last position and (with a road provider) the"
            + " street line",
            description = "geometry is an encoded polyline6 only when a road provider (OSRM) drew it; null otherwise -"
                    + " draw straight lines and say so. reorder says whether the pending stops may be reordered now.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public PortalRouteView route(CompanyScope scope, @PathVariable UUID tripId) {
        return service.route(scope, tripId);
    }

    @PostMapping("/{tripId}/stop-sequence/preview")
    @PreAuthorize("hasAuthority('portal.stop:execute')")
    @Operation(summary = "What a new order of my pending stops would do: km, minutes, windows before and after",
            description = "Writes nothing. 409 stop-reorder-disabled, stop-reorder-not-on-road or stop-sequence-changed;"
                    + " 400 when stopIds repeat a stop or name one that is not on the trip.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public StopSequencePreviewView preview(CompanyScope scope, @PathVariable UUID tripId,
            @Valid @RequestBody StopSequenceRequest request) {
        return service.preview(scope, tripId, request);
    }

    @PutMapping("/{tripId}/stop-sequence")
    @PreAuthorize("hasAuthority('portal.stop:execute')")
    @Operation(summary = "Save the new order of my pending stops (FREE) or propose it to the office (APPROVAL)",
            description = "Requires Idempotency-Key and tripVersion. Only while the trip is IN_TRANSIT. outcome APPLIED,"
                    + " PROPOSED or REPLAYED, with the route as it is now.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public StopReorderResultView reorder(CompanyScope scope, @PathVariable UUID tripId,
            @RequestHeader(name = ApiHeaders.IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @Valid @RequestBody StopSequenceRequest request) {
        DriverStopSequenceService.ReorderOutcome outcome = service.reorder(scope, tripId, idempotencyKey, request);
        // Read after the commit, so the answer is the route everybody now sees.
        return new StopReorderResultView(outcome.outcome(), outcome.proposalId(), service.route(scope, tripId));
    }
}
