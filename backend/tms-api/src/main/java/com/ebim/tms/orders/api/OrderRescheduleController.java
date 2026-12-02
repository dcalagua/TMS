package com.ebim.tms.orders.api;

import com.ebim.tms.orders.application.OrderBulkRescheduleService;
import com.ebim.tms.orders.application.OrderBulkRescheduleService.BulkRescheduleResult;
import com.ebim.tms.orders.application.OrderDetailView;
import com.ebim.tms.orders.application.OrderRedeliveryService;
import com.ebim.tms.orders.application.OrderRedeliveryService.RedeliveryModeView;
import com.ebim.tms.orders.application.OrderRedeliveryService.RedeliveryPreview;
import com.ebim.tms.orders.application.OrderRescheduleService;
import com.ebim.tms.orders.application.OrderRescheduleService.OrderRescheduleView;
import com.ebim.tms.orders.application.RescheduleRequests.BulkRescheduleRequest;
import com.ebim.tms.orders.application.RescheduleRequests.RedeliveryRequest;
import com.ebim.tms.orders.application.RescheduleRequests.RescheduleRequest;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * «Reprogramar» and «Reeditar» (migration V95, ADR-043): a new service date for an order that has not
 * left, and a new linked order for what a failed or partial delivery still owes.
 */
@RestController
@RequestMapping("${tms.api.base-path}/orders")
@Tag(name = "Orders", description = "Transport orders: header, lines and the V1 status lifecycle")
public class OrderRescheduleController {

    private final OrderRescheduleService rescheduleService;
    private final OrderBulkRescheduleService bulkRescheduleService;
    private final OrderRedeliveryService redeliveryService;

    public OrderRescheduleController(OrderRescheduleService rescheduleService,
            OrderBulkRescheduleService bulkRescheduleService, OrderRedeliveryService redeliveryService) {
        this.rescheduleService = rescheduleService;
        this.bulkRescheduleService = bulkRescheduleService;
        this.redeliveryService = redeliveryService;
    }

    @PostMapping("/{id}/reschedule")
    @PreAuthorize("hasAuthority('orders.order:manage')")
    @Operation(summary = "Give an order a new service date with a reason («Reprogramar»)",
            description = "For an order in the pool or on a trip that has not left (DRAFT, CONFIRMED or "
                    + "READY_FOR_DISPATCH with no warehouse dispatch): it comes off that trip in the same transaction "
                    + "(planning.trip:manage), and a confirmed plan announces SHIPMENT_CHANGED. The date is today or "
                    + "later in the company's zone and differs from the current one; OTHER needs a note. 409 when the "
                    + "order is on the road, closed out or cancelled, or is the only order of a confirmed trip.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public OrderDetailView reschedule(CompanyScope scope, @PathVariable UUID id,
            @Valid @RequestBody RescheduleRequest request) {
        return rescheduleService.reschedule(scope, id, request);
    }

    @PostMapping("/reschedule")
    @PreAuthorize("hasAuthority('orders.order:manage')")
    @Operation(summary = "Reschedule several orders to one date with one reason, each by the single-order rule",
            description = "Items are independent, each its own transaction: 200 when every order was rescheduled, "
                    + "207 when any was refused, with one result per order.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ResponseEntity<BulkRescheduleResult> rescheduleAll(CompanyScope scope,
            @Valid @RequestBody BulkRescheduleRequest request) {
        BulkRescheduleResult result = bulkRescheduleService.rescheduleAll(scope, request);
        return ResponseEntity.status(result.anyRefused() ? HttpStatus.MULTI_STATUS : HttpStatus.OK).body(result);
    }

    @GetMapping("/{id}/reschedules")
    @PreAuthorize("hasAuthority('orders.order:read')")
    @Operation(summary = "The reschedule history of an order, newest first")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public List<OrderRescheduleView> history(CompanyScope scope, @PathVariable UUID id) {
        return rescheduleService.history(scope, id);
    }

    @GetMapping("/redelivery-mode")
    @PreAuthorize("hasAuthority('orders.order:read')")
    @Operation(summary = "The company's redelivery mode: REOPEN or REDELIVERY_ORDER",
            description = "Read by the order screens to offer «Reabrir» or «Reeditar». Set it under "
                    + "/admin/companies/current/order-redelivery.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public RedeliveryModeView redeliveryMode(CompanyScope scope) {
        return redeliveryService.mode(scope);
    }

    @GetMapping("/{id}/redelivery-preview")
    @PreAuthorize("hasAuthority('orders.order:read')")
    @Operation(summary = "What «Reeditar» would create: the number, the pending lines and the cash balance",
            description = "allowed=false carries the refusal, e.g. a partial delivery recorded without per-product "
                    + "quantities.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public RedeliveryPreview redeliveryPreview(CompanyScope scope, @PathVariable UUID id) {
        return redeliveryService.preview(scope, id);
    }

    @PostMapping("/{id}/redelivery")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('orders.order:manage')")
    @Operation(summary = "Create a redelivery order for what a failed or partial delivery still owes («Reeditar»)",
            description = "Only from DELIVERY_FAILED or PARTIALLY_DELIVERED, and not while the order has a live "
                    + "redelivery. The new order <root>-R<n> carries the pending quantity of each line, the unpaid "
                    + "cash-on-delivery balance, the same customer, destination, contact and windows, and is "
                    + "READY_FOR_PLANNING on the new date. Publishes ORDER_REDELIVERY_CREATED.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public OrderDetailView createRedelivery(CompanyScope scope, @PathVariable UUID id,
            @Valid @RequestBody RedeliveryRequest request) {
        return redeliveryService.create(scope, id, request);
    }
}
