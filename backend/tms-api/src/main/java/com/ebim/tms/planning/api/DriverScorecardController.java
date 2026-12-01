package com.ebim.tms.planning.api;

import com.ebim.tms.planning.application.DriverScorecardService;
import com.ebim.tms.planning.application.DriverScorecardView;
import com.ebim.tms.planning.application.KpiFilter;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The driver scorecard (ADR-041 section 2): per driver and per carrier, how deliveries went over a
 * range of operating days. Read and never written.
 *
 * <p>{@code monitoring.transport:read}, as the carrier scorecard, and no new permission (capability
 * {@code DRIVER_SCORECARD_VIEW} for the menu). Cash-on-delivery differences are answered null, inside the
 * service, for a caller without {@code settlement.invoice:read}.
 */
@RestController
@RequestMapping("${tms.api.base-path}/reporting/driver-scorecard")
@Tag(name = "Driver scorecard", description = "Read-only performance of each driver over a range of operating days")
public class DriverScorecardController {

    private final DriverScorecardService service;

    public DriverScorecardController(DriverScorecardService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('monitoring.transport:read')")
    @Operation(summary = "Ranking of drivers, and their carriers, over a range of operating days")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public DriverScorecardView report(CompanyScope scope, @ModelAttribute KpiFilter filter,
            @RequestParam(name = "carrierId", required = false) UUID carrierId) {
        return service.report(scope, filter, carrierId);
    }

    @GetMapping("/trips")
    @PreAuthorize("hasAuthority('monitoring.transport:read')")
    @Operation(summary = "The trips one driver's row was counted from")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public DriverScorecardView.TripsView trips(CompanyScope scope, @ModelAttribute KpiFilter filter,
            @RequestParam("driverId") UUID driverId) {
        return service.trips(scope, filter, driverId);
    }
}
