package com.ebim.tms.orders.api;

import com.ebim.tms.orders.application.CashOnDeliveryService;
import com.ebim.tms.orders.application.CashOnDeliveryService.CashOnDeliveryRequest;
import com.ebim.tms.orders.application.CashOnDeliveryService.CashOnDeliveryView;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * An order's cash-on-delivery terms (V93, ADR-041 section 1): the amount to collect at the door, its
 * currency and the accepted methods. Read with {@code orders.order:read}, set and removed with
 * {@code orders.order:manage} - they are part of keying the order, and no new permission exists for them.
 */
@RestController
@RequestMapping("${tms.api.base-path}/orders/{orderId}/cash-on-delivery")
@Tag(name = "Order cash on delivery", description = "What an order asks to be collected on delivery (a record: TMS moves no money)")
public class OrderCashOnDeliveryController {

    private final CashOnDeliveryService service;

    public OrderCashOnDeliveryController(CashOnDeliveryService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('orders.order:read')")
    @Operation(summary = "The order's cash-on-delivery terms", description = "204 when the order has nothing to collect.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ResponseEntity<CashOnDeliveryView> get(CompanyScope scope, @PathVariable UUID orderId) {
        return service.find(scope, orderId).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping
    @PreAuthorize("hasAuthority('orders.order:manage')")
    @Operation(summary = "Set or replace the amount to collect on delivery",
            description = "currency (ISO 4217), amount > 0 with at most two decimals, acceptedMethods among CASH, "
                    + "TRANSFER, YAPE_PLIN, CHECK, CREDIT. Refused on a cancelled order.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public CashOnDeliveryView set(CompanyScope scope, @PathVariable UUID orderId,
            @RequestBody CashOnDeliveryRequest request) {
        return service.set(scope, orderId, request, CashOnDeliveryService.Source.OFFICE);
    }

    @DeleteMapping
    @PreAuthorize("hasAuthority('orders.order:manage')")
    @Operation(summary = "Remove the order's cash-on-delivery terms: nothing to collect")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ResponseEntity<Void> remove(CompanyScope scope, @PathVariable UUID orderId) {
        service.remove(scope, orderId);
        return ResponseEntity.noContent().build();
    }
}
