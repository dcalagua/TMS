package com.ebim.tms.integration.connector.api;

import com.ebim.tms.integration.connector.application.ConnectionTestView;
import com.ebim.tms.integration.connector.application.ConnectorPollResult;
import com.ebim.tms.integration.connector.application.OrderConnectorEventView;
import com.ebim.tms.integration.connector.application.OrderConnectorRequest;
import com.ebim.tms.integration.connector.application.OrderConnectorService;
import com.ebim.tms.integration.connector.application.OrderConnectorView;
import com.ebim.tms.integration.connector.application.OrderSourceView;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageResponse;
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
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * «Configuración › Integraciones › Conectores de pedidos» (ADR-038), on the user-facing API.
 *
 * <p>Same permissions as the integration credentials, because a connector is one: reading needs
 * {@code integration.client:read}, everything that changes, tests or runs a connector needs
 * {@code integration.client:manage}. The one exception is {@link #sourceOfOrder}: which shop an order
 * came from is part of reading the order.
 */
@RestController
@RequestMapping("${tms.api.base-path}/order-connectors")
@Tag(name = "Order connectors", description = "Shopify, WooCommerce and Odoo order intake (ADR-038)")
public class OrderConnectorController {

    private static final String COMPANY = "Id of a company the caller is a member of";

    private final OrderConnectorService service;

    public OrderConnectorController(OrderConnectorService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('integration.client:read')")
    @Operation(summary = "List the order connectors of the selected company")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public List<OrderConnectorView> list(CompanyScope scope) {
        return service.list(scope);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('integration.client:read')")
    @Operation(summary = "Get one order connector")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public OrderConnectorView get(CompanyScope scope, @PathVariable UUID id) {
        return service.get(scope, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('integration.client:manage')")
    @Operation(summary = "Create an order connector",
            description = "Also issues the integration credential the connector acts as. The secret in the request "
                    + "(shop signing secret or Odoo API key) is stored encrypted and never returned.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public OrderConnectorView create(CompanyScope scope, @Valid @RequestBody OrderConnectorRequest request) {
        return service.create(scope, request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('integration.client:manage')")
    @Operation(summary = "Change an order connector's mapping, secret or switch")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public OrderConnectorView update(CompanyScope scope, @PathVariable UUID id,
            @Valid @RequestBody OrderConnectorRequest request) {
        return service.update(scope, id, request);
    }

    @PostMapping("/{id}/enable")
    @PreAuthorize("hasAuthority('integration.client:manage')")
    @Operation(summary = "Switch a connector on")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public OrderConnectorView enable(CompanyScope scope, @PathVariable UUID id,
            @RequestParam(required = false) Long version) {
        return service.setEnabled(scope, id, true, version);
    }

    @PostMapping("/{id}/disable")
    @PreAuthorize("hasAuthority('integration.client:manage')")
    @Operation(summary = "Switch a connector off",
            description = "A shop's webhooks are then answered 409 and retried by the shop; Odoo is not polled.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public OrderConnectorView disable(CompanyScope scope, @PathVariable UUID id,
            @RequestParam(required = false) Long version) {
        return service.setEnabled(scope, id, false, version);
    }

    @PostMapping("/{id}/test")
    @PreAuthorize("hasAuthority('integration.client:manage')")
    @Operation(summary = "Test a connector",
            description = "Odoo: logs in and counts the outgoing deliveries in the mapped states. A shop: reports "
                    + "whether a signed webhook has arrived.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public ConnectionTestView test(CompanyScope scope, @PathVariable UUID id) {
        return service.test(scope, id);
    }

    @PostMapping("/{id}/sync")
    @PreAuthorize("hasAuthority('integration.client:manage')")
    @Operation(summary = "Poll an Odoo or SAP Business One connector now", description = "One poll, by the poller's rules.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public ConnectorPollResult sync(CompanyScope scope, @PathVariable UUID id) {
        return service.syncNow(scope, id);
    }

    @GetMapping("/{id}/events")
    @PreAuthorize("hasAuthority('integration.client:read')")
    @Operation(summary = "The connector's event log, newest first")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public PageResponse<OrderConnectorEventView> events(CompanyScope scope, @PathVariable UUID id,
            @RequestParam(required = false) String status, @ModelAttribute PageQuery pageQuery) {
        return service.events(scope, id, status, pageQuery);
    }

    @PostMapping("/{id}/events/{eventId}/retry")
    @PreAuthorize("hasAuthority('integration.client:manage')")
    @Operation(summary = "Retry a FAILED event from its stored payload")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public OrderConnectorEventView retry(CompanyScope scope, @PathVariable UUID id, @PathVariable UUID eventId) {
        return service.retry(scope, id, eventId);
    }

    @GetMapping("/order-sources/{orderId}")
    @PreAuthorize("hasAnyAuthority('orders.order:read', 'integration.client:read')")
    @Operation(summary = "Which connector an order came from",
            description = "Empty when no connector wrote it. Names the shop and its order number, nothing else.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true, description = COMPANY)
    public List<OrderSourceView> sourceOfOrder(CompanyScope scope, @PathVariable UUID orderId) {
        return service.sourceOf(scope, orderId);
    }
}
