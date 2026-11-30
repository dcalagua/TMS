package com.ebim.tms.intelligence.application.ask;

import com.ebim.tms.intelligence.application.AiToolDefinition;
import com.ebim.tms.orders.application.OrderFilter;
import com.ebim.tms.orders.application.OrderService;
import com.ebim.tms.orders.application.OrderView;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * "¿En qué estado está el pedido 4501?" - the orders list ({@link OrderService#list}) searched by
 * number, as the orders screen's search box does (contains, case-insensitive). Status, fulfilment,
 * service date, origin and destination by code and name, route, weight and volume. No address, no
 * contact.
 */
@Component
public class OrderLookupTool implements AskTool {

    static final int MAX_ROWS = 5;

    private final OrderService orderService;

    public OrderLookupTool(OrderService orderService) {
        this.orderService = orderService;
    }

    @Override
    public AiToolDefinition definition() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("orderNumber", AskArgs.stringProperty("The order number or part of it, 3 to 40 characters."));
        return new AiToolDefinition("order_lookup",
                "Find transport orders by order number (partial match, up to " + MAX_ROWS + "): status, fulfilment "
                        + "status, service date, customer, origin, destination, route, weight and volume. Call this when "
                        + "the user asks about a specific order.",
                AskArgs.object(properties, List.of("orderNumber")));
    }

    @Override
    public Permission permission() {
        return Permission.ORDERS_ORDER_READ;
    }

    @Override
    public AskToolOutput execute(CompanyScope scope, Map<String, Object> input) {
        String number = new AskArgs(input).text("orderNumber", 3, 40);
        PageResponse<OrderView> page = orderService.list(scope,
                new OrderFilter(number, null, null, null, null, null, null), new PageQuery(0, MAX_ROWS, null));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("search", number);
        data.put("matchesTotal", page.totalElements());
        data.put("orders", page.content().stream().map(order -> {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("orderNumber", order.orderNumber());
            view.put("customer", order.customerName());
            view.put("status", order.status() == null ? null : order.status().name());
            view.put("fulfillment", order.fulfillmentStatus() == null ? null : order.fulfillmentStatus().name());
            view.put("serviceDate", order.serviceDate() == null ? null : order.serviceDate().toString());
            view.put("priority", order.priority() == null ? null : order.priority().name());
            view.put("origin", order.originCode());
            view.put("destinationCode", order.destinationCode());
            view.put("destinationName", order.destinationName());
            view.put("route", order.routeCode());
            view.put("weightKg", order.totalWeightKg());
            view.put("volumeM3", order.totalVolumeM3());
            view.put("pendingWeightKg", order.pendingWeightKg());
            return view;
        }).toList());
        return new AskToolOutput(data, page.content().size(), List.of(new AskView.Link("Pedidos",
                "/orders?orderNumber=" + URLEncoder.encode(number, StandardCharsets.UTF_8))));
    }
}
