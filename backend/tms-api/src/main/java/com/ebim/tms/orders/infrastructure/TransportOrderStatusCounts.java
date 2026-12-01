package com.ebim.tms.orders.infrastructure;

import com.ebim.tms.orders.domain.OrderStatus;
import com.ebim.tms.orders.domain.TransportOrder;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

/**
 * How many orders match a filter, per status, in one grouped read (workstream E2).
 *
 * <p>The orders screen used to ask {@code GET /orders?size=1&status=X} once per status - eight
 * COUNTs over the company's whole order history on every visit, each a scan of every order in that
 * status. One {@code GROUP BY status} over the same {@link Specification} answers all eight with a
 * single pass.
 */
@Component
public class TransportOrderStatusCounts {

    @PersistenceContext
    private EntityManager entityManager;

    /** Every status, zero when nothing matches. {@code specification} must already carry the company. */
    public Map<OrderStatus, Long> count(Specification<TransportOrder> specification) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Tuple> query = cb.createTupleQuery();
        Root<TransportOrder> root = query.from(TransportOrder.class);
        Predicate where = specification.toPredicate(root, query, cb);
        query.multiselect(root.get("status"), cb.count(root));
        if (where != null) {
            query.where(where);
        }
        query.groupBy(root.get("status"));
        Map<OrderStatus, Long> counts = new EnumMap<>(OrderStatus.class);
        for (OrderStatus status : OrderStatus.values()) {
            counts.put(status, 0L);
        }
        for (Tuple row : entityManager.createQuery(query).getResultList()) {
            counts.put(row.get(0, OrderStatus.class), row.get(1, Long.class));
        }
        return counts;
    }
}
