package com.ebim.tms.orders.api;

import com.ebim.tms.orders.application.OrderTypeRequest;
import com.ebim.tms.orders.application.OrderTypeService;
import com.ebim.tms.orders.application.OrderTypeView;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * «Maestros › Tipos de pedido» (V94, ADR-042). Read by whoever reads orders or locations (the order
 * form offers the types); written with the master-data permission, like any other master.
 */
@RestController
@RequestMapping("${tms.api.base-path}/masterdata/order-types")
@Tag(name = "Order types", description = "Order document types and the prefix of their numbers")
public class OrderTypeController {

    private final OrderTypeService service;

    public OrderTypeController(OrderTypeService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('orders.order:read', 'masterdata.location:read')")
    @Operation(summary = "List the company's order types")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public List<OrderTypeView> list(CompanyScope scope) {
        return service.list(scope);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Create an order type")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public OrderTypeView create(CompanyScope scope, @Valid @RequestBody OrderTypeRequest request) {
        return service.create(scope, request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Update an order type (code, name, prefix, active)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public OrderTypeView update(CompanyScope scope, @PathVariable UUID id, @Valid @RequestBody OrderTypeRequest request) {
        return service.update(scope, id, request);
    }
}
