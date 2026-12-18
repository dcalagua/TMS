package com.ebim.tms.orders.infrastructure;

import com.ebim.tms.orders.application.OrderFilter;
import com.ebim.tms.orders.application.port.TransportOrderStorePort;
import com.ebim.tms.orders.domain.OrderStatus;
import com.ebim.tms.orders.domain.TransportOrder;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import com.ebim.tms.shared.reference.PlannableOrderQuery;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

/** {@link TransportOrderStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class TransportOrderStoreAdapter implements TransportOrderStorePort {

    private final TransportOrderRepository orders;
    private final TransportOrderStatusCounts statusCounts;

    public TransportOrderStoreAdapter(TransportOrderRepository orders, TransportOrderStatusCounts statusCounts) {
        this.orders = orders;
        this.statusCounts = statusCounts;
    }

    @Override
    public List<OrderStatusCount> countByStatusForServiceDates(UUID companyId, LocalDate from, LocalDate to) {
        return orders.countByStatusForServiceDates(companyId, from, to);
    }

    @Override
    public boolean existsByCompanyIdAndExternalSourceAndExternalReference(UUID companyId, String externalSource,
            String externalReference) {
        return orders.existsByCompanyIdAndExternalSourceAndExternalReference(companyId, externalSource,
                externalReference);
    }

    @Override
    public boolean existsByCompanyIdAndExternalSourceAndExternalReferenceAndIdNot(UUID companyId,
            String externalSource, String externalReference, UUID id) {
        return orders.existsByCompanyIdAndExternalSourceAndExternalReferenceAndIdNot(companyId, externalSource,
                externalReference, id);
    }

    @Override
    public List<TransportOrder> findAllById(Iterable<UUID> ids) {
        return orders.findAllById(ids);
    }

    @Override
    public Optional<TransportOrder> findByCompanyIdAndExternalSourceAndExternalReference(UUID companyId,
            String externalSource, String externalReference) {
        return orders.findByCompanyIdAndExternalSourceAndExternalReference(companyId, externalSource,
                externalReference);
    }

    @Override
    public Optional<TransportOrder> findByCompanyIdAndOrderNumber(UUID companyId, String orderNumber) {
        return orders.findByCompanyIdAndOrderNumber(companyId, orderNumber);
    }

    @Override
    public Optional<TransportOrder> findByIdAndCompanyId(UUID id, UUID companyId) {
        return orders.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public Optional<TransportOrder> findByIdAndCompanyIdForUpdate(UUID id, UUID companyId) {
        return orders.findByIdAndCompanyIdForUpdate(id, companyId);
    }

    @Override
    public List<TransportOrder> findByIdInAndCompanyId(Collection<UUID> ids, UUID companyId) {
        return orders.findByIdInAndCompanyId(ids, companyId);
    }

    @Override
    public List<String> findExistingExternalReferences(UUID companyId, String externalSource,
            Collection<String> references) {
        return orders.findExistingExternalReferences(companyId, externalSource, references);
    }

    @Override
    public List<TransportOrder> findWithMeasuredLines(Collection<UUID> ids, UUID companyId) {
        return orders.findWithMeasuredLines(ids, companyId);
    }

    @Override
    public void flush() {
        orders.flush();
    }

    @Override
    public long nextOrderNumberValue() {
        return orders.nextOrderNumberValue();
    }

    @Override
    public List<Long> nextOrderNumberValues(int count) {
        return orders.nextOrderNumberValues(count);
    }

    @Override
    public List<TransportOrder> saveAll(Iterable<TransportOrder> entities) {
        return orders.saveAll(entities);
    }

    @Override
    public TransportOrder saveAndFlush(TransportOrder entity) {
        return orders.saveAndFlush(entity);
    }

    @Override
    public void lockAndRefresh(Collection<UUID> ids, UUID companyId) {
        orders.lockAndRefresh(ids, companyId);
    }

    @Override
    public List<TransportOrder> findWidgetCandidates(UUID companyId, String orderNumber, String reference,
            int limit) {
        return orders.findWidgetCandidates(companyId, orderNumber, reference, PageRequest.of(0, limit));
    }

    @Override
    public PageResponse<TransportOrder> findPublishable(UUID companyId, Collection<OrderStatus> statuses,
            OffsetDateTime updatedSince, int page, int size) {
        // Two repository queries, never one with a nullable bound: see TransportOrderRepository.findPublishable.
        PageRequest pageable = PageRequest.of(page, size);
        return SpringDataPages.response(updatedSince == null ? orders.findPublishable(companyId, statuses,
                pageable) : orders.findPublishable(companyId, statuses, updatedSince, pageable), page, size);
    }

    @Override
    public PageResponse<TransportOrder> findPage(UUID companyId, OrderFilter filter, List<SortTerm> order, int page,
            int size) {
        return pageOf(TransportOrderSpecifications.matching(companyId, filter.orderNumber(), filter.originId(),
                filter.destinationId(), filter.serviceDateFrom(), filter.serviceDateTo(), filter.status(),
                filter.priority()), order, page, size);
    }

    @Override
    public Map<OrderStatus, Long> countByStatus(UUID companyId, OrderFilter filter) {
        return statusCounts.count(TransportOrderSpecifications.matching(companyId, filter.orderNumber(),
                filter.originId(), filter.destinationId(), filter.serviceDateFrom(), filter.serviceDateTo(), null,
                filter.priority()));
    }

    @Override
    public PageResponse<TransportOrder> findPlanningCandidates(PlannableOrderQuery query, List<SortTerm> order,
            int page, int size) {
        var specification = TransportOrderSpecifications.matching(query.companyId(), query.orderNumber(),
                query.originId(), query.destinationId(), query.serviceDate(), query.serviceDate(),
                OrderStatus.READY_FOR_PLANNING,
                null) .and(OrderSchedulingSpecifications.noActiveBlockingHold(query.companyId()));
        return pageOf(specification, order, page, size);
    }

    @Override
    public PageResponse<TransportOrder> findBoardPage(UUID companyId, BoardCriteria criteria, List<SortTerm> order,
            int page, int size) {
        return pageOf(board(companyId, criteria), order, page, size);
    }

    @Override
    public long countBoard(UUID companyId, BoardCriteria criteria) {
        return orders.count(board(companyId, criteria));
    }

    @Override
    public List<TransportOrder> findBoard(UUID companyId, BoardCriteria criteria, List<SortTerm> order) {
        return orders.findAll(board(companyId, criteria), SpringDataPages.sort(order));
    }

    private PageResponse<TransportOrder> pageOf(Specification<TransportOrder> specification, List<SortTerm> order,
            int page, int size) {
        return SpringDataPages.response(orders.findAll(specification, SpringDataPages.request(page, size, order)),
                page, size);
    }

    private static Specification<TransportOrder> board(UUID companyId, BoardCriteria criteria) {
        return OrderSchedulingSpecifications.board(companyId, criteria.orderNumber(), criteria.originId(),
                criteria.serviceDateFrom(), criteria.serviceDateTo(), criteria.statuses(), criteria.priority(),
                criteria.customer(), criteria.hasHold(), criteria.rescheduledOnly());
    }
}
