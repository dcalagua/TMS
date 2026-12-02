package com.ebim.tms.planning.api;

import com.ebim.tms.planning.application.CodCollectionService;
import com.ebim.tms.planning.application.PortalCashSummaryService;
import com.ebim.tms.planning.application.PortalCashSummaryView;
import com.ebim.tms.planning.application.PortalExecutionService;
import com.ebim.tms.planning.application.PortalTripDetailView;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.reference.CashPaymentMethod;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * The carrier portal's cash (V98, ADR-046): «Mi caja», and the payments of collection tasks at a stop. Kept
 * apart from {@link PortalTripController} so the stop-execution surface does not grow for it; the same
 * boundary, window and {@code Idempotency-Key} rules apply ({@link PortalExecutionService}). TMS records and
 * moves no money (D-01).
 */
@RestController
@RequestMapping("${tms.api.base-path}/portal")
@Tag(name = "Carrier portal", description = "The trips of my carrier and the documents to deliver")
public class PortalCashController {

    private final PortalCashSummaryService summaries;
    private final PortalExecutionService execution;

    public PortalCashController(PortalCashSummaryService summaries, PortalExecutionService execution) {
        this.summaries = summaries;
        this.execution = execution;
    }

    @GetMapping("/cash-summary")
    @PreAuthorize("hasAuthority('portal.trip:read')")
    @Operation(summary = "«Mi caja»: what I collected on one day's trips, per currency and method, and what is "
            + "still to collect and to hand in",
            description = "A driver sees their own trips; a carrier operator every trip of the carrier. date "
                    + "defaults to today in the company's zone.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public PortalCashSummaryView summary(CompanyScope scope,
            @RequestParam(name = "date", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return summaries.summary(scope, date);
    }

    @PostMapping(path = "/trips/{tripId}/stops/{stopId}/collection-tasks/{taskId}/collections",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('portal.delivery:report')")
    @Operation(summary = "Record a payment of a collection task (a debt without a delivery) at a stop of my trip",
            description = "method CASH|TRANSFER|YAPE_PLIN|CHECK, amount > 0 in the task's currency, optional "
                    + "reference and voucher photo; Idempotency-Key required. 409 cod-feature-disabled when the "
                    + "company does not collect without a delivery; 409 when the stop was not reached or the amount "
                    + "is above what the task still asks; 404 when the task is not on this stop of this trip.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public PortalTripDetailView collectTask(CompanyScope scope, @PathVariable UUID tripId, @PathVariable UUID stopId,
            @PathVariable UUID taskId,
            @RequestHeader(name = ApiHeaders.IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @RequestParam("method") CashPaymentMethod method,
            @RequestParam("amount") BigDecimal amount,
            @RequestParam(name = "currency", required = false) String currency,
            @RequestParam(name = "reference", required = false) String reference,
            @RequestParam(name = "notes", required = false) String notes,
            @RequestParam(name = "collectedAt", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime collectedAt,
            @RequestParam(name = "voucher", required = false) MultipartFile voucher) {
        return execution.collectTask(scope, tripId, stopId, taskId, idempotencyKey,
                new CodCollectionService.CollectionCommand(method, amount, currency, reference, notes, collectedAt,
                        voucher == null || voucher.isEmpty() ? null : PortalTripController.toUpload(voucher)));
    }
}
