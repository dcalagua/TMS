package com.ebim.tms.intelligence.api;

import com.ebim.tms.intelligence.application.hub.AiHubService;
import com.ebim.tms.intelligence.application.hub.AiHubSettings;
import com.ebim.tms.intelligence.application.hub.AiHubSettingsRequest;
import com.ebim.tms.intelligence.application.hub.AiHubSettingsView;
import com.ebim.tms.intelligence.application.hub.AiHubView;
import com.ebim.tms.intelligence.application.hub.AiInsightsService;
import com.ebim.tms.intelligence.application.hub.AiValueService;
import com.ebim.tms.intelligence.application.hub.AiValueViews.ValueReportView;
import com.ebim.tms.intelligence.application.hub.ProactiveAiAlertService;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The AI hub (ADR-035 addendum "AI hub"): «Centro de IA» and «Valor generado». No new permission:
 * reading needs the copilot's ({@code intelligence.copilot:read}) and each fact family is read under
 * its own read permission; changing the hub's settings or sweeping now needs the AI administrator's
 * ({@code intelligence.settings:manage}). Nothing here calls a model.
 */
@RestController
@RequestMapping("${tms.api.base-path}/intelligence")
@Tag(name = "Intelligence", description = "AI-assisted briefings and explanations (deterministic rules + model narration)")
public class AiHubController {

    private final AiHubService hubService;
    private final AiInsightsService insightsService;
    private final AiValueService valueService;
    private final ProactiveAiAlertService proactiveService;

    public AiHubController(AiHubService hubService, AiInsightsService insightsService, AiValueService valueService,
            ProactiveAiAlertService proactiveService) {
        this.hubService = hubService;
        this.insightsService = insightsService;
        this.valueService = valueService;
        this.proactiveService = proactiveService;
    }

    @GetMapping("/hub")
    @PreAuthorize("hasAnyAuthority('intelligence.copilot:read', 'intelligence.settings:manage')")
    @Operation(summary = "Every AI capability for the company: where it lives, whether it is on and why, usage and budget")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public AiHubView hub(CompanyScope scope) {
        refuseCarrier(scope);
        return hubService.hub(scope);
    }

    @GetMapping("/hub/insights")
    @PreAuthorize("hasAuthority('intelligence.copilot:read')")
    @Operation(summary = "Today's proactive insights, each family under its own read permission (no model call)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public AiInsightsService.InsightsView insights(CompanyScope scope) {
        refuseCarrier(scope);
        return insightsService.today(scope);
    }

    @GetMapping("/hub/settings")
    @PreAuthorize("hasAnyAuthority('intelligence.copilot:read', 'intelligence.settings:manage')")
    @Operation(summary = "The hub's settings: proactive alerts and the assumptions behind «Valor generado»")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public AiHubSettingsView settings(CompanyScope scope) {
        refuseCarrier(scope);
        return AiHubSettingsView.from(valueService.settings(scope));
    }

    @PutMapping("/hub/settings")
    @PreAuthorize("hasAuthority('intelligence.settings:manage')")
    @Operation(summary = "Change the proactive alerts switch and the value assumptions (audited)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public AiHubSettingsView updateSettings(CompanyScope scope, @RequestBody AiHubSettingsRequest request) {
        refuseCarrier(scope);
        return AiHubSettingsView.from(valueService.updateSettings(scope, request));
    }

    /**
     * Runs the proactive sweep for this company now - the one the scheduled job runs when it is on.
     * Raises in-app alerts only, at most one per trip, type and day; returns counts.
     */
    @PostMapping("/hub/proactive/scan")
    @PreAuthorize("hasAuthority('intelligence.settings:manage')")
    @Operation(summary = "Sweep for proactive AI alerts now (HIGH delay risk on the road, CRITICAL copilot findings)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ProactiveAiAlertService.ScanResult scan(CompanyScope scope) {
        refuseCarrier(scope);
        return proactiveService.scan(scope);
    }

    @GetMapping("/value")
    @PreAuthorize("hasAuthority('intelligence.copilot:read')")
    @Operation(summary = "What TMS and its AI saved over a range, with every formula's inputs (no model call)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ValueReportView value(CompanyScope scope,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        refuseCarrier(scope);
        return valueService.report(scope, from, to);
    }

    /** A carrier-portal membership (ADR-018) holds none of these permissions; refused anyway, explicitly. */
    private static void refuseCarrier(CompanyScope scope) {
        if (scope.isCarrierScoped()) {
            throw new AccessDeniedException("The AI hub is not available to carrier users.");
        }
    }
}
