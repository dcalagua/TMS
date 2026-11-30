package com.ebim.tms.orders.api;

import com.ebim.tms.orders.application.TrackingWidgetService;
import com.ebim.tms.orders.application.TrackingWidgetService.TrackingWidgetRequest;
import com.ebim.tms.orders.application.TrackingWidgetService.TrackingWidgetView;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * «Widget de seguimiento» (V86, ADR-029 addendum 2). Guarded by the customer notification permissions of
 * V80 - what the company shows its customers is the same decision as what it tells them - so no new
 * permission exists for it.
 */
@RestController
@RequestMapping("${tms.api.base-path}/tracking-widget")
@Tag(name = "Tracking widget", description = "The embeddable order tracking widget for the shipper's website")
public class TrackingWidgetController {

    private static final String READ =
            "hasAuthority('notification.customer_message:read') or hasAuthority('notification.customer_policy:manage')";
    private static final String MANAGE = "hasAuthority('notification.customer_policy:manage')";

    private final TrackingWidgetService service;

    public TrackingWidgetController(TrackingWidgetService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize(READ)
    @Operation(summary = "The company's tracking widget: on/off, key, allowed origins, colour")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TrackingWidgetView view(CompanyScope scope) {
        return service.view(scope);
    }

    @PutMapping
    @PreAuthorize(MANAGE)
    @Operation(summary = "Configure the tracking widget",
            description = "Origins are https://host[:port] (http only for localhost), at most 20, no wildcards. "
                    + "The first save creates the widget and its public key.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TrackingWidgetView save(CompanyScope scope, @Valid @RequestBody TrackingWidgetRequest request) {
        return service.save(scope, request);
    }

    @PostMapping("/rotate-key")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Give the widget a new key; snippets with the old one stop working")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public TrackingWidgetView rotateKey(CompanyScope scope) {
        return service.rotateKey(scope);
    }
}
