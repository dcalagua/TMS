package com.ebim.tms.intelligence.api;

import com.ebim.tms.intelligence.application.AiSettingsRequest;
import com.ebim.tms.intelligence.application.AiSettingsService;
import com.ebim.tms.intelligence.application.AiSettingsView;
import com.ebim.tms.intelligence.application.ask.AskRequest;
import com.ebim.tms.intelligence.application.ask.AskTmsService;
import com.ebim.tms.intelligence.application.ask.AskView;
import com.ebim.tms.intelligence.application.copilot.BriefingView;
import com.ebim.tms.intelligence.application.copilot.ControlTowerBriefingService;
import com.ebim.tms.intelligence.application.settlement.DiscrepancyExplainer;
import com.ebim.tms.intelligence.application.settlement.DiscrepancyExplanationView;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI assistance (ADR-035). Every answer carries deterministic findings first; the model's words are
 * an addition the response labels ({@code aiStatus}). Nothing here changes business state except
 * the company's own AI switch - including {@code /ask}, whose tools are read-only.
 */
@RestController
@RequestMapping("${tms.api.base-path}/intelligence")
@Tag(name = "Intelligence", description = "AI-assisted briefings and explanations (deterministic rules + model narration)")
public class IntelligenceController {

    private final ControlTowerBriefingService briefingService;
    private final DiscrepancyExplainer discrepancyExplainer;
    private final AiSettingsService settingsService;
    private final AskTmsService askTmsService;

    public IntelligenceController(ControlTowerBriefingService briefingService, DiscrepancyExplainer discrepancyExplainer,
            AiSettingsService settingsService, AskTmsService askTmsService) {
        this.briefingService = briefingService;
        this.discrepancyExplainer = discrepancyExplainer;
        this.settingsService = settingsService;
        this.askTmsService = askTmsService;
    }

    /**
     * IA-1. Requires the copilot permission; each fact family (control tower, fleet documents) is
     * additionally read only when the caller holds its own read permission.
     */
    @GetMapping("/control-tower/briefing")
    @PreAuthorize("hasAuthority('intelligence.copilot:read')")
    @Operation(summary = "Shift briefing: ranked deterministic findings, narrated by AI when enabled")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public BriefingView briefing(CompanyScope scope,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return briefingService.briefing(scope, date);
    }

    /**
     * IA-3. A POST because it may spend model tokens; it recommends and changes nothing. 429 when the
     * company's daily AI budget is spent.
     */
    @PostMapping("/settlement/discrepancies/{id}/explanation")
    @PreAuthorize("hasAuthority('intelligence.copilot:read') and hasAuthority('settlement.invoice:read')")
    @Operation(summary = "Explain a carrier invoice discrepancy and recommend an action (never applies it)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public DiscrepancyExplanationView explainDiscrepancy(CompanyScope scope, @PathVariable UUID id) {
        return discrepancyExplainer.explain(scope, id);
    }

    /**
     * «Pregúntale al TMS» (ADR-035 addendum): a read-only question answered by the model with tools
     * that read the company's data through the owning modules' services, each gated by the caller's
     * own read permission. The conversation is held by the client; nothing is stored. A POST because
     * it spends model tokens; 429 when the company's daily AI budget is spent.
     */
    @PostMapping("/ask")
    @PreAuthorize("hasAuthority('intelligence.copilot:read')")
    @Operation(summary = "Ask a read-only question about the company's operation (AI with read-only tools)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public AskView ask(CompanyScope scope, @Valid @RequestBody AskRequest request) {
        return askTmsService.ask(scope, request);
    }

    @GetMapping("/settings")
    @PreAuthorize("hasAnyAuthority('intelligence.copilot:read', 'intelligence.settings:manage')")
    @Operation(summary = "Whether AI assistance is on for the company, and today's usage against the budget")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public AiSettingsView settings(CompanyScope scope) {
        return settingsService.view(scope);
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('intelligence.settings:manage')")
    @Operation(summary = "Turn AI assistance on or off for the company")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public AiSettingsView updateSettings(CompanyScope scope, @Valid @RequestBody AiSettingsRequest request) {
        return settingsService.update(scope, request);
    }
}
