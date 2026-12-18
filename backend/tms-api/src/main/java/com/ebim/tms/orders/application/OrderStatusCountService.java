package com.ebim.tms.orders.application;

import com.ebim.tms.orders.application.port.TransportOrderStorePort;
import com.ebim.tms.orders.domain.OrderStatus;
import com.ebim.tms.shared.security.CompanyScope;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link OrderService#list}'s {@code totalElements} for every status at once (workstream E2).
 *
 * <p>The same filter as the list, with its status ignored - which is exactly what the orders screen
 * asked eight times, once per status tab, on every visit and every filter change.
 */
@Service
public class OrderStatusCountService {

    private final TransportOrderStorePort transportOrderStore;

    public OrderStatusCountService(TransportOrderStorePort transportOrderStore) {
        this.transportOrderStore = transportOrderStore;
    }

    @Transactional(readOnly = true)
    public OrderStatusCountsView counts(CompanyScope scope, OrderFilter filter) {
        OrderFilter effective = filter == null ? new OrderFilter(null, null, null, null, null, null, null) : filter;
        Map<OrderStatus, Long> counts = transportOrderStore.countByStatus(scope.companyId(), effective);
        return new OrderStatusCountsView(counts, counts.values().stream().mapToLong(Long::longValue).sum());
    }
}
