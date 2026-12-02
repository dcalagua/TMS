package com.ebim.tms.iam.api;

import com.ebim.tms.iam.application.OrderRedeliverySettingsService;
import com.ebim.tms.iam.application.OrderRedeliverySettingsService.OrderRedeliverySettingsView;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The redelivery mode of the selected company (V95, ADR-043). */
@RestController
@RequestMapping("${tms.api.base-path}/admin/companies/current/order-redelivery")
@Tag(name = "Company administration", description = "The company profile, its settings, and adding a company")
public class OrderRedeliverySettingsController {

    private final OrderRedeliverySettingsService service;

    public OrderRedeliverySettingsController(OrderRedeliverySettingsService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('iam.company:read')")
    @Operation(summary = "The redelivery mode of the selected company: REOPEN or REDELIVERY_ORDER")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public OrderRedeliverySettingsView current(CompanyScope scope) {
        return service.current(scope);
    }

    @PutMapping
    @PreAuthorize("hasAuthority('iam.company:manage')")
    @Operation(summary = "Set the redelivery mode: REOPEN (default, the same order back to the pool) or "
            + "REDELIVERY_ORDER (a new linked order <root>-R<n>; reopen is refused)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public OrderRedeliverySettingsView update(CompanyScope scope, @RequestBody OrderRedeliverySettingsView request) {
        return service.update(scope, request);
    }
}
