package com.ebim.tms.orders.application;

import com.ebim.tms.orders.domain.OrderStatus;
import com.ebim.tms.orders.domain.TransportOrder;
import com.ebim.tms.orders.infrastructure.TransportOrderRepository;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.reference.OrderPublicationPort;
import com.ebim.tms.shared.reference.PublishedOrder;
import java.time.OffsetDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code orders}' implementation of {@link OrderPublicationPort}: what a partner reads back about an
 * order (V61, WAREHOUSE_EXECUTION_V1 7.4). The key, the status and the cancellation - nothing a
 * partner could use to change the order.
 */
@Service
public class OrderPublicationService implements OrderPublicationPort {

    private final TransportOrderRepository transportOrderRepository;

    public OrderPublicationService(TransportOrderRepository transportOrderRepository) {
        this.transportOrderRepository = transportOrderRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PublishedOrder> findByOrderNumber(UUID companyId, String orderNumber) {
        return transportOrderRepository.findByCompanyIdAndOrderNumber(companyId, orderNumber)
                .map(order -> toPublished(order, originalsOf(companyId, List.of(order))));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<PublishedOrder> search(UUID companyId, Set<String> statuses, OffsetDateTime updatedSince,
            PageQuery pageQuery) {
        Set<OrderStatus> wanted = EnumSet.noneOf(OrderStatus.class);
        statuses.forEach(code -> wanted.add(OrderStatus.valueOf(code)));
        PageRequest pageable = PageRequest.of(pageQuery.pageNumber(), pageQuery.pageSize());
        Page<TransportOrder> page = updatedSince == null
                ? transportOrderRepository.findPublishable(companyId, wanted, pageable)
                : transportOrderRepository.findPublishable(companyId, wanted, updatedSince, pageable);
        Map<UUID, TransportOrder> originals = originalsOf(companyId, page.getContent());
        List<PublishedOrder> content = page.getContent().stream().map(order -> toPublished(order, originals)).toList();
        return new PageResponse<>(content, pageQuery.pageNumber(), pageQuery.pageSize(), page.getTotalElements());
    }

    /**
     * {@code cancelledAt} is the last update of a cancelled order: once cancelled it cannot be edited,
     * planned or held into another state, so nothing touches the row after the cancellation.
     */
    private static PublishedOrder toPublished(TransportOrder order, Map<UUID, TransportOrder> originals) {
        boolean cancelled = order.status() == OrderStatus.CANCELLED;
        return new PublishedOrder(order.id(), order.orderNumber(), order.externalSource(), order.externalReference(),
                order.status().name(), cancelled ? order.updatedAt() : null, cancelled ? order.cancelReason() : null,
                order.updatedAt(), redeliveryOf(order,
                        order.redeliveryOfOrderId() == null ? null : originals.get(order.redeliveryOfOrderId())));
    }

    /** The originals of the redeliveries on a page, in one query (V95, ADR-043). */
    private Map<UUID, TransportOrder> originalsOf(UUID companyId, List<TransportOrder> orders) {
        Set<UUID> ids = orders.stream().map(TransportOrder::redeliveryOfOrderId).filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return transportOrderRepository.findByIdInAndCompanyId(ids, companyId).stream()
                .collect(Collectors.toMap(TransportOrder::id, Function.identity()));
    }

    /** The redelivery block: the original's number and ERP key, the chain and the pending lines. */
    private static PublishedOrder.Redelivery redeliveryOf(TransportOrder order, TransportOrder original) {
        if (!order.isRedelivery()) {
            return null;
        }
        String suffix = "-R" + order.redeliveryAttempt();
        String rootNumber = order.orderNumber().endsWith(suffix)
                ? order.orderNumber().substring(0, order.orderNumber().length() - suffix.length())
                : null;
        List<PublishedOrder.Line> lines = order.lines().stream()
                .map(line -> new PublishedOrder.Line(line.lineNumber(), line.materialCode(), line.materialDescription(),
                        line.quantity(), line.uom()))
                .toList();
        return new PublishedOrder.Redelivery(original == null ? null : original.orderNumber(),
                original == null ? null : original.externalSource(),
                original == null ? null : original.externalReference(), rootNumber, order.redeliveryAttempt(),
                order.redeliveryReasonCode() == null ? null : order.redeliveryReasonCode().name(), lines);
    }
}
