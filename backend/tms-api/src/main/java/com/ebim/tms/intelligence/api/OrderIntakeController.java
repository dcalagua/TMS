package com.ebim.tms.intelligence.api;

import com.ebim.tms.intelligence.application.intake.OrderIntakeAssistant;
import com.ebim.tms.intelligence.application.intake.OrderIntakeRequest;
import com.ebim.tms.intelligence.application.intake.OrderIntakeView;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * IA-4 (ADR-035 addendum): order drafts from free text. Returns drafts only; the orders are created
 * by the screen through {@code POST /api/v1/orders}, one by one, after the person confirms.
 *
 * <p>Gated by the copilot permission <em>and</em> {@code orders.order:manage} - reading drafts is
 * only useful to someone who may create the orders, and creating many from a paste must not be an
 * easier authorisation than creating one by hand.
 */
@RestController
@RequestMapping("${tms.api.base-path}/intelligence/orders")
@Tag(name = "Intelligence", description = "AI-assisted briefings and explanations (deterministic rules + model narration)")
public class OrderIntakeController {

    private final OrderIntakeAssistant intake;

    public OrderIntakeController(OrderIntakeAssistant intake) {
        this.intake = intake;
    }

    @PostMapping("/intake")
    @PreAuthorize("hasAuthority('intelligence.copilot:read') and hasAuthority('orders.order:manage')")
    @Operation(summary = "Read order drafts out of a pasted email, chat message or spreadsheet (creates nothing)",
            description = "The model reads the text; masters are resolved by code then by name similarity against "
                    + "the company's own masters (RESOLVED / AMBIGUOUS with candidates / UNKNOWN). aiStatus other "
                    + "than GENERATED means no drafts. 429 when the company's daily AI budget is spent.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public OrderIntakeView intake(CompanyScope scope, @Valid @RequestBody OrderIntakeRequest request) {
        return intake.read(scope, request);
    }
}
