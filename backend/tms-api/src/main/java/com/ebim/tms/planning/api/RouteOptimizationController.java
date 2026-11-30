package com.ebim.tms.planning.api;

import com.ebim.tms.planning.application.AutoPlanComparisonView;
import com.ebim.tms.planning.application.AutoPlanningService;
import com.ebim.tms.planning.application.SequenceApplyRequest;
import com.ebim.tms.planning.application.SequenceOptimizationView;
import com.ebim.tms.planning.application.SequencePreviewRequest;
import com.ebim.tms.planning.application.TripDetailView;
import com.ebim.tms.planning.application.TripSequenceOptimizationService;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Route sequence optimisation (ADR-034): one trip's stop order, and several engines compared on
 * one planning run.
 *
 * <p><b>Authorities are the existing ones.</b> Asking for a proposal or measuring a draft order
 * writes nothing and needs {@code planning.trip:read}; applying one is a stop reorder and needs
 * {@code planning.trip:manage}, exactly like {@code PUT /planning/trips/{id}/stops}. Comparing
 * engines is an auto-plan preview and needs what the preview needs. No new permission, so no role
 * has to be re-granted for the feature to be usable.
 *
 * <p>The two "measure" endpoints are POSTs because they compute something, not because they write:
 * a proposal is a search, and a draft order travels in the body.
 */
@RestController
@RequestMapping("${tms.api.base-path}/planning")
@Tag(name = "Route optimisation", description = "Stop sequence optimisation and engine comparison (ADR-034)")
public class RouteOptimizationController {

    private final TripSequenceOptimizationService sequenceService;
    private final AutoPlanningService autoPlanningService;

    public RouteOptimizationController(TripSequenceOptimizationService sequenceService,
            AutoPlanningService autoPlanningService) {
        this.sequenceService = sequenceService;
        this.autoPlanningService = autoPlanningService;
    }

    @PostMapping("/trips/{id}/sequence-optimization")
    @PreAuthorize("hasAuthority('planning.trip:read')")
    @Operation(summary = "Propose the best stop order for a trip (writes nothing)",
            description = "Before/after kilometres, durations, window violations and ETAs, with the routing "
                    + "provenance (ROAD or ESTIMATE). Never worse than the current order: when nothing better "
                    + "is found, `improved` is false and the proposal is the current order.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public SequenceOptimizationView propose(CompanyScope scope, @PathVariable UUID id) {
        return sequenceService.propose(scope, id);
    }

    @PostMapping("/trips/{id}/sequence-optimization/preview")
    @PreAuthorize("hasAuthority('planning.trip:read')")
    @Operation(summary = "Measure a hand-drafted stop order against the current one (writes nothing)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public SequenceOptimizationView preview(CompanyScope scope, @PathVariable UUID id,
            @Valid @RequestBody SequencePreviewRequest request) {
        return sequenceService.preview(scope, id, request);
    }

    @PostMapping("/trips/{id}/sequence-optimization/apply")
    @PreAuthorize("hasAuthority('planning.trip:manage')")
    @Operation(summary = "Apply a reviewed stop order (optimised or manual) and recompute the ETAs",
            description = "Refused with 409 once the trip has left, or when its version is not the one the "
                    + "proposal was computed on.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TripDetailView apply(CompanyScope scope, @PathVariable UUID id,
            @Valid @RequestBody SequenceApplyRequest request) {
        return sequenceService.apply(scope, id, request);
    }

    @GetMapping("/runs/{id}/auto-plan/comparison")
    @PreAuthorize("hasAuthority('planning.plan:read') and hasAuthority('orders.order:read')")
    @Operation(summary = "Compare planning engines on the same run, measured with one ruler (writes nothing)",
            description = "`engines` is a comma-separated list; omitted, every engine. Kilometres, trips and "
                    + "utilisation of each proposal, and the kilometre saving against HEURISTIC_V1.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public AutoPlanComparisonView compare(CompanyScope scope, @PathVariable UUID id,
            @RequestParam(name = "engines", required = false) List<String> engines) {
        return autoPlanningService.compare(scope, id, engines);
    }
}
