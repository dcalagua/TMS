package com.ebim.tms.planning.api;

import com.ebim.tms.planning.application.DriverStopSequenceService;
import com.ebim.tms.planning.application.StopSequenceDecisionRequest;
import com.ebim.tms.planning.application.StopSequenceProposalsView;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The office's side of the driver's stop order (ADR-045): who chose the current order, and the driver's
 * proposals in a company whose {@code driver_stop_reorder} is {@code APPROVAL} - approve (re-validated and
 * applied as the office's en-route path does, source DRIVER) or reject with a reason.
 */
@RestController
@RequestMapping("${tms.api.base-path}/planning/trips/{tripId}/stop-sequence-proposals")
@Tag(name = "Dynamic replanning", description = "En-route re-optimisation and urgent order insertion (ADR-037)")
public class StopSequenceProposalController {

    private final DriverStopSequenceService service;

    public StopSequenceProposalController(DriverStopSequenceService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('planning.trip:read')")
    @Operation(summary = "Who chose the trip's stop order, and the driver's proposals, newest first")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public StopSequenceProposalsView list(CompanyScope scope, @PathVariable UUID tripId) {
        return service.proposals(scope, tripId);
    }

    @PostMapping("/{proposalId}/approve")
    @PreAuthorize("hasAuthority('planning.trip:manage')")
    @Operation(summary = "Approve a driver's stop order: applied at once, source DRIVER, the approver recorded",
            description = "409 stop-reorder-proposal-closed, stop-reorder-not-on-road or stop-sequence-changed (the"
                    + " pending stops are no longer the proposed ones, or the optional version is stale).")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public StopSequenceProposalsView approve(CompanyScope scope, @PathVariable UUID tripId,
            @PathVariable UUID proposalId, @Valid @RequestBody(required = false) StopSequenceDecisionRequest request) {
        return service.approve(scope, tripId, proposalId, request);
    }

    @PostMapping("/{proposalId}/reject")
    @PreAuthorize("hasAuthority('planning.trip:manage')")
    @Operation(summary = "Reject a driver's stop order with a reason the driver reads in the chat")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public StopSequenceProposalsView reject(CompanyScope scope, @PathVariable UUID tripId,
            @PathVariable UUID proposalId, @Valid @RequestBody StopSequenceDecisionRequest request) {
        return service.reject(scope, tripId, proposalId, request);
    }
}
