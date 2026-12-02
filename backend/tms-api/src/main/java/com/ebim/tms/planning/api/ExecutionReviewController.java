package com.ebim.tms.planning.api;

import com.ebim.tms.planning.application.KpiExportFile;
import com.ebim.tms.planning.application.review.ExecutionReviewService;
import com.ebim.tms.planning.application.review.ExecutionReviewViews;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * «Retroalimentación de viajes» (ADR-047): the review of one trip and the company-wide reports - the
 * findings of a period, totals per carrier or driver, and places whose stored location or service time does
 * not match what happens there. Office monitoring: {@code monitoring.transport:read}; recomputing a review
 * is {@code planning.trip:execute}. Nothing here moves a lifecycle.
 */
@RestController
@RequestMapping("${tms.api.base-path}/planning")
@Tag(name = "Trip execution review", description = "What happened on the road: findings and reports")
public class ExecutionReviewController {

    private final ExecutionReviewService reviews;

    public ExecutionReviewController(ExecutionReviewService reviews) {
        this.reviews = reviews;
    }

    @GetMapping("/trips/{tripId}/execution-review")
    @PreAuthorize("hasAuthority('monitoring.transport:read')")
    @Operation(summary = "How one trip ran: GPS coverage and findings",
            description = "The stored review when current, else one computed now (provisional: true).")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ExecutionReviewViews.TripReview review(CompanyScope scope, @PathVariable UUID tripId) {
        return reviews.review(scope, tripId);
    }

    @PostMapping("/trips/{tripId}/execution-review/recompute")
    @PreAuthorize("hasAuthority('planning.trip:execute')")
    @Operation(summary = "Recompute and store the review of one trip")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ExecutionReviewViews.TripReview recompute(CompanyScope scope, @PathVariable UUID tripId) {
        return reviews.recompute(scope, tripId);
    }

    @GetMapping("/execution-review/findings")
    @PreAuthorize("hasAuthority('monitoring.transport:read')")
    @Operation(summary = "The findings of the trips that left in a period (company zone, at most 92 days)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    @SuppressWarnings("java:S107")
    public PageResponse<ExecutionReviewViews.FindingRow> findings(CompanyScope scope,
            @RequestParam(name = "dateFrom", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate dateFrom,
            @RequestParam(name = "dateTo", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate dateTo,
            @RequestParam(name = "type", required = false) String type,
            @RequestParam(name = "carrierId", required = false) UUID carrierId,
            @RequestParam(name = "driverId", required = false) UUID driverId,
            @RequestParam(name = "locationId", required = false) UUID locationId,
            @ModelAttribute PageQuery pageQuery) {
        return reviews.findings(scope, dateFrom, dateTo, type, carrierId, driverId, locationId, pageQuery);
    }

    @GetMapping("/execution-review/findings/export")
    @PreAuthorize("hasAuthority('monitoring.transport:read')")
    @Operation(summary = "The same findings as CSV (semicolon-separated, UTF-8 with BOM, at most 20 000 rows)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    @SuppressWarnings("java:S107")
    public ResponseEntity<Resource> export(CompanyScope scope,
            @RequestParam(name = "dateFrom", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate dateFrom,
            @RequestParam(name = "dateTo", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate dateTo,
            @RequestParam(name = "type", required = false) String type,
            @RequestParam(name = "carrierId", required = false) UUID carrierId,
            @RequestParam(name = "driverId", required = false) UUID driverId,
            @RequestParam(name = "locationId", required = false) UUID locationId) {
        KpiExportFile file = reviews.export(scope, dateFrom, dateTo, type, carrierId, driverId, locationId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.fileName())
                        .build()
                        .toString())
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .contentLength(file.content().length)
                .cacheControl(CacheControl.noStore())
                .body(new ByteArrayResource(file.content()));
    }

    @GetMapping("/execution-review/summary")
    @PreAuthorize("hasAuthority('monitoring.transport:read')")
    @Operation(summary = "Findings and minutes lost per carrier or driver over a period")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ExecutionReviewViews.Summary summary(CompanyScope scope,
            @RequestParam(name = "dateFrom", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate dateFrom,
            @RequestParam(name = "dateTo", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate dateTo,
            @RequestParam(name = "groupBy", defaultValue = "CARRIER") String groupBy) {
        return reviews.summary(scope, dateFrom, dateTo, groupBy);
    }

    @GetMapping("/execution-review/locations")
    @PreAuthorize("hasAuthority('monitoring.transport:read')")
    @Operation(summary = "Places: where «Llegué» is really pressed, and how long the stop really takes")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public List<ExecutionReviewViews.LocationRow> locations(CompanyScope scope,
            @RequestParam(name = "dateFrom", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate dateFrom,
            @RequestParam(name = "dateTo", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate dateTo,
            @RequestParam(name = "onlyIssues", defaultValue = "false") boolean onlyIssues) {
        return reviews.locations(scope, dateFrom, dateTo, onlyIssues);
    }
}
