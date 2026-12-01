package com.ebim.tms.planning.api;

import com.ebim.tms.planning.application.FleetSimulationRequest;
import com.ebim.tms.planning.application.FleetSimulationService;
import com.ebim.tms.planning.application.FleetSimulationView;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The fleet simulator (ADR-040): a planning run's day planned under several fleets, windows or
 * depots, side by side.
 *
 * <p><b>No new permission.</b> A simulation is an auto-plan preview asked several times - it reads
 * the run's eligible orders and free fleet, plans with {@code OPTIMIZED_VRP_V1} and writes nothing -
 * so it needs exactly what the preview and the engine comparison need. A POST because it computes
 * (a bounded search per scenario) and the scenarios travel in the body, not because it writes.
 */
@RestController
@RequestMapping("${tms.api.base-path}/planning")
@Tag(name = "Fleet simulator", description = "What-if fleet sizing on a planning run's day (ADR-040)")
public class FleetSimulationController {

    private final FleetSimulationService simulationService;

    public FleetSimulationController(FleetSimulationService simulationService) {
        this.simulationService = simulationService;
    }

    @PostMapping("/runs/{id}/fleet-simulation")
    @PreAuthorize("hasAuthority('planning.plan:read') and hasAuthority('orders.order:read')")
    @Operation(summary = "Simulate the run's day with other fleets, windows or depots (writes nothing)",
            description = "The current free fleet is always simulated first as the baseline. Each scenario is "
                    + "planned by OPTIMIZED_VRP_V1 and measured with one ruler: trips, km, hours, utilisation, late "
                    + "stops, estimated cost (rate cards / own-fleet profiles) and CO2 (V73 factors). Bounded by "
                    + "tms.planning.fleet-simulation.*; a scenario past the budget comes back TIMED_OUT.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public FleetSimulationView simulate(CompanyScope scope, @PathVariable UUID id,
            @Valid @RequestBody FleetSimulationRequest request) {
        return simulationService.simulate(scope, id, request);
    }
}
