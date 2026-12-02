package com.ebim.tms.iam.api;

import com.ebim.tms.iam.application.CashOnDeliverySettingsService;
import com.ebim.tms.iam.application.CashOnDeliverySettingsService.CashOnDeliverySettingsView;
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

/** The cash-on-delivery switches of the selected company (V98, ADR-046). */
@RestController
@RequestMapping("${tms.api.base-path}/admin/companies/current/cash-on-delivery-settings")
@Tag(name = "Company administration", description = "The company profile, its settings, and adding a company")
public class CashOnDeliverySettingsController {

    private final CashOnDeliverySettingsService service;

    public CashOnDeliverySettingsController(CashOnDeliverySettingsService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('iam.company:read')")
    @Operation(summary = "The cash-on-delivery switches: collect on a failed delivery, collection tasks")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public CashOnDeliverySettingsView current(CompanyScope scope) {
        return service.current(scope);
    }

    @PutMapping
    @PreAuthorize("hasAuthority('iam.company:manage')")
    @Operation(summary = "Set the cash-on-delivery switches (both required booleans, both default false)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public CashOnDeliverySettingsView update(CompanyScope scope, @RequestBody CashOnDeliverySettingsView request) {
        return service.update(scope, request);
    }
}
