package com.ebim.tms.planning.api;

import com.ebim.tms.planning.application.EnRouteApplyRequest;
import com.ebim.tms.planning.application.EnRouteOptimizationService;
import com.ebim.tms.planning.application.EnRouteOptimizationView;
import com.ebim.tms.planning.application.InsertionApplyRequest;
import com.ebim.tms.planning.application.InsertionOptionsView;
import com.ebim.tms.planning.application.TripDetailView;
import com.ebim.tms.planning.application.UrgentInsertionService;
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
 * Same-day replanning (ADR-037): re-optimising a trip on the road, and inserting an urgent order into
 * one of today's trips.
 *
 * <p><b>Authorities are the existing ones</b>, as in ADR-034: asking writes nothing and needs
 * {@code planning.trip:read} (plus {@code orders.order:read} to look at an order); applying is a stop
 * reorder or an assignment and needs {@code planning.trip:manage}. No permission is added.
 *
 * <p>The proposal endpoints are POSTs because they compute something, not because they write.
 */
@RestController
@RequestMapping("${tms.api.base-path}/planning")
@Tag(name = "Dynamic replanning", description = "En-route re-optimisation and urgent order insertion (ADR-037)")
public class DynamicPlanningController {

    private final EnRouteOptimizationService enRoute;
    private final UrgentInsertionService urgent;

    public DynamicPlanningController(EnRouteOptimizationService enRoute, UrgentInsertionService urgent) {
        this.enRoute = enRoute;
        this.urgent = urgent;
    }

    @PostMapping("/trips/{id}/en-route-optimization")
    @PreAuthorize("hasAuthority('planning.trip:read')")
    @Operation(summary = "Propose a new order for the pending stops of a trip on the road (writes nothing)",
            description = "Measured from where the vehicle is now (the stop it is at, its last fresh position, the"
                    + " last stop it resolved, else the origin). Stops already reached stay where they are. Never"
                    + " worse than the current order: `comparison.improved` is false when nothing better exists.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public EnRouteOptimizationView proposeEnRoute(CompanyScope scope, @PathVariable UUID id) {
        return enRoute.propose(scope, id);
    }

    @PostMapping("/trips/{id}/en-route-optimization/apply")
    @PreAuthorize("hasAuthority('planning.trip:manage')")
    @Operation(summary = "Apply a new order of the pending stops of a trip on the road",
            description = "Re-stamps the ETAs from the vehicle's position, writes a message to the driver in the"
                    + " trip chat and tells the customers whose ETA moved. 409 when the trip is not in transit, its"
                    + " version is stale, or its pending stops changed since the proposal.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TripDetailView applyEnRoute(CompanyScope scope, @PathVariable UUID id,
            @Valid @RequestBody EnRouteApplyRequest request) {
        return enRoute.apply(scope, id, request);
    }

    @PostMapping("/orders/{orderId}/insertion-options")
    @PreAuthorize("hasAuthority('planning.trip:read') and hasAuthority('orders.order:read')")
    @Operation(summary = "Rank today's trips that could take an urgent order (writes nothing)",
            description = "Cheapest feasible insertion into each of today's trips from the order's origin:"
                    + " added km and minutes, new ETA, windows at risk, capacity left and how far the truck is now."
                    + " A trip on the road is offered only on condition that the goods are already on board.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public InsertionOptionsView insertionOptions(CompanyScope scope, @PathVariable UUID orderId) {
        return urgent.options(scope, orderId);
    }

    @PostMapping("/orders/{orderId}/insertion-options/apply")
    @PreAuthorize("hasAuthority('planning.trip:manage')")
    @Operation(summary = "Insert an urgent order into the chosen trip",
            description = "Through the trip assignment rules (origin, date, capacity, ledger, audit). 409 when the"
                    + " trip's version is stale, it is loaded, or it is on the road and `goodsOnBoard` is not true.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TripDetailView applyInsertion(CompanyScope scope, @PathVariable UUID orderId,
            @Valid @RequestBody InsertionApplyRequest request) {
        return urgent.apply(scope, orderId, request);
    }
}
