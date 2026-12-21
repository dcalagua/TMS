package com.ebim.tms.iam.api;

import com.ebim.tms.iam.application.DriverAppSettingsService.DriverAppSettingsRequest;
import com.ebim.tms.iam.application.DriverAppSettingsService;
import com.ebim.tms.iam.application.DriverAppSettingsService.DriverAppSettingsView;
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

/** The driver-app settings of the selected company (V82, ADR-018 addendum). */
@RestController
@RequestMapping("${tms.api.base-path}/admin/companies/current/driver-app")
@Tag(name = "Company administration", description = "The company profile, its settings, and adding a company")
public class DriverAppSettingsController {

    private final DriverAppSettingsService service;

    public DriverAppSettingsController(DriverAppSettingsService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('iam.company:read')")
    @Operation(summary = "The driver-app settings of the selected company: the load check mode")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public DriverAppSettingsView current(CompanyScope scope) {
        return service.current(scope);
    }

    @PutMapping
    @PreAuthorize("hasAuthority('iam.company:manage')")
    @Operation(summary = "Set the load check mode (OFF, OPTIONAL, REQUIRED), whether drivers may start trips and"
            + " whether they may reorder their pending stops (FREE, APPROVAL, DISABLED)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public DriverAppSettingsView update(CompanyScope scope, @RequestBody DriverAppSettingsRequest request) {
        return service.update(scope, request);
    }
}
