package com.ebim.tms.orders.api;

import com.ebim.tms.orders.application.DeliverySurveyReportService;
import com.ebim.tms.orders.application.DeliverySurveySummaryView;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The delivery surveys, read back by the office (V80, ADR-029 addendum): the satisfaction tile. */
@RestController
@RequestMapping("${tms.api.base-path}/delivery-surveys")
@Tag(name = "Delivery surveys", description = "Customer ratings of deliveries, given through tracking links")
public class DeliverySurveyController {

    private final DeliverySurveyReportService service;

    public DeliverySurveyController(DeliverySurveyReportService service) {
        this.service = service;
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('orders.order:read')")
    @Operation(summary = "Average rating, distribution, NPS-like score and the latest comments of a period")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public DeliverySurveySummaryView summary(CompanyScope scope,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.summary(scope, from, to);
    }
}
