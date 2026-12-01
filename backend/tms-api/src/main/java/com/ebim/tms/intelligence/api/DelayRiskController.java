package com.ebim.tms.intelligence.api;

import com.ebim.tms.intelligence.application.delayrisk.CachedDelayRisk;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskService;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskViews.BacktestView;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskViews.FitView;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskViews.TripsView;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * IA-8: predictive delay risk learned from the company's own history (ADR-036).
 *
 * <p>Reading needs the copilot permission AND the monitoring one: a prediction is about trips, and
 * the copilot adds judgement to facts a person may already see - it never widens them (ADR-035).
 * Refitting is the AI administrator's ({@code intelligence.settings:manage}). No new permission.
 *
 * <p>Predictions inform people. None moves a lifecycle, stamps an ETA or notifies a customer.
 */
@RestController
@RequestMapping("${tms.api.base-path}/intelligence/delay-risk")
@Tag(name = "Intelligence", description = "AI-assisted briefings and explanations (deterministic rules + model narration)")
public class DelayRiskController {

    private final DelayRiskService service;
    private final CachedDelayRisk cached;

    public DelayRiskController(DelayRiskService service, CachedDelayRisk cached) {
        this.service = service;
        this.cached = cached;
    }

    @GetMapping("/trips")
    @PreAuthorize("hasAuthority('intelligence.copilot:read') and hasAuthority('monitoring.transport:read')")
    @Operation(summary = "Delay risk per trip and stop: probability, expected delay, band and why",
            description = "The day's confirmed, ready and on-road trips (and every trip on the road when the date is "
                    + "today). Scored on read from the company's fitted model (HISTORY) or the deterministic rule "
                    + "(RULE) when history is thin. Informative only.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ResponseEntity<TripsView> trips(CompanyScope scope,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Parameter(description = "Only this trip (the trip workspace). Omitted: every trip of the day")
            @RequestParam(required = false) UUID tripId,
            @Parameter(description = "false leaves each trip's stops list empty - the trip-level figures are "
                    + "unchanged. For screens that draw one badge per trip; default true")
            @RequestParam(name = "stops", required = false, defaultValue = "true") boolean stops) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(cached.trips(scope, date, tripId, stops));
    }

    @PostMapping("/fit")
    @PreAuthorize("hasAuthority('intelligence.settings:manage')")
    @Operation(summary = "Refit the company's delay-risk model from its served stops, now",
            description = "Bounded by tms.delay-risk.fit.lookback-days and max-observations. Replaces the company's "
                    + "model; audited.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public FitView fit(CompanyScope scope) {
        FitView fitted = service.fit(scope);
        // The new model applies from the next read, not after the read cache expires (workstream E2).
        cached.evictCompany(scope.companyId());
        return fitted;
    }

    @GetMapping("/backtest")
    @PreAuthorize("hasAuthority('intelligence.copilot:read') and hasAuthority('monitoring.transport:read')")
    @Operation(summary = "Calibration: predicted against actual for a past period (at most 92 days)",
            description = "Fits on the days before 'from' only and scores the stops served between 'from' and 'to'. "
                    + "Writes nothing.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public BacktestView backtest(CompanyScope scope,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.backtest(scope, from, to);
    }
}
