package com.ebim.tms.planning.api;

import com.ebim.tms.planning.application.CodCollectionService;
import com.ebim.tms.planning.application.CodCollectionService.AdjustmentCommand;
import com.ebim.tms.planning.application.CodCollectionService.CollectionCommand;
import com.ebim.tms.planning.application.CodCollectionService.HandoverCommand;
import com.ebim.tms.planning.application.CodCollectionService.HandoverDecision;
import com.ebim.tms.planning.application.CodReportService;
import com.ebim.tms.planning.application.CodViews;
import com.ebim.tms.planning.application.KpiExportFile;
import com.ebim.tms.planning.application.KpiFilter;
import com.ebim.tms.shared.reference.CashPaymentMethod;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * «Cobranza en ruta» (V93, ADR-041): cash on delivery as recorded, for the office.
 *
 * <p><b>No new permission.</b> Reading is {@code settlement.invoice:read} - the finance reader's
 * authority; recording a payment the driver could not enter, a correction or a count of the driver's
 * cash is {@code settlement.payment:record}; confirming that count is {@code settlement.payment:confirm},
 * and never by whoever recorded it (four eyes, V67's rule, checked in the service and in the database).
 * TMS records what happened and moves no money (D-01).
 */
@RestController
@RequestMapping("${tms.api.base-path}/cash-on-delivery")
@Tag(name = "Cash on delivery", description = "Expected vs collected on the road, and the driver's cash hand-over")
public class CashOnDeliveryController {

    private final CodReportService reports;
    private final CodCollectionService collections;

    public CashOnDeliveryController(CodReportService reports, CodCollectionService collections) {
        this.reports = reports;
        this.collections = collections;
    }

    /** A payment typed in the office. */
    public record OfficeCollectionRequest(CashPaymentMethod method, BigDecimal amount, String currency,
            String reference, String notes, OffsetDateTime collectedAt) {
    }

    @GetMapping
    @PreAuthorize("hasAuthority('settlement.invoice:read')")
    @Operation(summary = "Expected vs collected per trip and currency over a range of operating days")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public CodViews.ReportView report(CompanyScope scope, @ModelAttribute KpiFilter filter,
            @RequestParam(name = "carrierId", required = false) UUID carrierId,
            @RequestParam(name = "driverId", required = false) UUID driverId) {
        return reports.report(scope, filter, carrierId, driverId);
    }

    @GetMapping("/export")
    @PreAuthorize("hasAuthority('settlement.invoice:read')")
    @Operation(summary = "Download the cash collected per order as CSV, for the ERP")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ResponseEntity<Resource> export(CompanyScope scope, @ModelAttribute KpiFilter filter,
            @RequestParam(name = "carrierId", required = false) UUID carrierId,
            @RequestParam(name = "driverId", required = false) UUID driverId) {
        KpiExportFile file = reports.export(scope, filter, carrierId, driverId);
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

    @GetMapping("/trips/{tripId}")
    @PreAuthorize("hasAuthority('settlement.invoice:read')")
    @Operation(summary = "One trip's orders, payments and cash hand-over")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public CodViews.TripDetailView trip(CompanyScope scope, @PathVariable UUID tripId) {
        return reports.trip(scope, tripId);
    }

    @GetMapping("/trips/{tripId}/collections/{collectionId}/voucher")
    @PreAuthorize("hasAuthority('settlement.invoice:read')")
    @Operation(summary = "Download the photo of a payment's voucher")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ResponseEntity<Resource> voucher(CompanyScope scope, @PathVariable UUID tripId,
            @PathVariable UUID collectionId) {
        return PortalTripController.asAttachment(collections.voucher(scope, tripId, collectionId));
    }

    @PostMapping("/trips/{tripId}/stops/{stopId}/orders/{orderId}/collections")
    @PreAuthorize("hasAuthority('settlement.payment:record')")
    @Operation(summary = "Record a payment the driver collected and could not enter",
            description = "The same rules as the portal: terms, currency, accepted method, delivered order, never "
                    + "above the order's amount. The trip must be on the road or completed.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public CodViews.TripDetailView collect(CompanyScope scope, @PathVariable UUID tripId, @PathVariable UUID stopId,
            @PathVariable UUID orderId, @RequestBody OfficeCollectionRequest request) {
        collections.collectInOffice(scope, tripId, stopId, orderId, new CollectionCommand(request.method(),
                request.amount(), request.currency(), request.reference(), request.notes(), request.collectedAt(),
                null));
        return reports.trip(scope, tripId);
    }

    @PostMapping("/trips/{tripId}/orders/{orderId}/adjustments")
    @PreAuthorize("hasAuthority('settlement.payment:record')")
    @Operation(summary = "Correct what was collected for an order, with a reason (signed amount)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public CodViews.TripDetailView adjust(CompanyScope scope, @PathVariable UUID tripId, @PathVariable UUID orderId,
            @RequestBody AdjustmentCommand request) {
        collections.adjust(scope, tripId, orderId, request);
        return reports.trip(scope, tripId);
    }

    @PostMapping("/trips/{tripId}/collection-tasks/{taskId}/collections")
    @PreAuthorize("hasAuthority('settlement.payment:record')")
    @Operation(summary = "Record a payment of a collection task the driver could not enter (V98)",
            description = "The same rules as the portal: the task is on this trip, its currency and methods, never "
                    + "above its amount; only while the company records collection tasks.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public CodViews.TripDetailView collectTask(CompanyScope scope, @PathVariable UUID tripId,
            @PathVariable UUID taskId, @RequestBody OfficeCollectionRequest request) {
        collections.collectTaskInOffice(scope, tripId, taskId, new CollectionCommand(request.method(),
                request.amount(), request.currency(), request.reference(), request.notes(), request.collectedAt(),
                null));
        return reports.trip(scope, tripId);
    }

    @PostMapping("/trips/{tripId}/collection-tasks/{taskId}/adjustments")
    @PreAuthorize("hasAuthority('settlement.payment:record')")
    @Operation(summary = "Correct what was collected for a collection task, with a reason (signed amount, V98)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public CodViews.TripDetailView adjustTask(CompanyScope scope, @PathVariable UUID tripId,
            @PathVariable UUID taskId, @RequestBody AdjustmentCommand request) {
        collections.adjustTask(scope, tripId, taskId, request);
        return reports.trip(scope, tripId);
    }

    @PostMapping("/trips/{tripId}/handovers")
    @PreAuthorize("hasAuthority('settlement.payment:record')")
    @Operation(summary = "Record the cash a driver handed in (first pair of eyes)",
            description = "With a confirmed count already there, this is a supplementary count of the cash and "
                    + "cheques collected after it (V98, E11); refused when nothing more was collected.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public CodViews.TripDetailView recordHandover(CompanyScope scope, @PathVariable UUID tripId,
            @RequestBody HandoverCommand request) {
        collections.recordHandover(scope, tripId, request);
        return reports.trip(scope, tripId);
    }

    @PostMapping("/handovers/{handoverId}/confirm")
    @PreAuthorize("hasAuthority('settlement.payment:confirm')")
    @Operation(summary = "Confirm a hand-over somebody else counted (second pair of eyes)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public CodViews.TripDetailView confirm(CompanyScope scope, @PathVariable UUID handoverId,
            @RequestBody(required = false) HandoverDecision request) {
        return reports.trip(scope, collections.confirm(scope, handoverId, request));
    }

    @PostMapping("/handovers/{handoverId}/reject")
    @PreAuthorize("hasAuthority('settlement.payment:confirm')")
    @Operation(summary = "Reject a hand-over count, with a reason, so it can be counted again")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public CodViews.TripDetailView reject(CompanyScope scope, @PathVariable UUID handoverId,
            @RequestBody HandoverDecision request) {
        return reports.trip(scope, collections.reject(scope, handoverId, request));
    }
}
