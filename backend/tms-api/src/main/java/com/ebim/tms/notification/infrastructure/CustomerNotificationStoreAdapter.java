package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.notification.application.port.CustomerNotificationStorePort;
import com.ebim.tms.notification.domain.CustomerNotification;
import com.ebim.tms.notification.domain.CustomerNotificationStatus;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import jakarta.persistence.criteria.Predicate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

/** {@link CustomerNotificationStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class CustomerNotificationStoreAdapter implements CustomerNotificationStorePort {

    private final CustomerNotificationRepository notifications;

    public CustomerNotificationStoreAdapter(CustomerNotificationRepository notifications) {
        this.notifications = notifications;
    }

    @Override
    public Optional<CustomerNotification> findByIdAndCompanyId(UUID id, UUID companyId) {
        return notifications.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public CustomerNotification saveAndFlush(CustomerNotification entity) {
        return notifications.saveAndFlush(entity);
    }

    @Override
    public PageResponse<CustomerNotification> findPage(UUID companyId, Criteria criteria, List<SortTerm> order,
            int page, int size) {
        return SpringDataPages.response( notifications.findAll(matching(companyId, criteria),
                SpringDataPages.request(page, size, order)), page, size);
    }

    @Override
    public Map<CustomerNotificationStatus, Long> countByStatusSince(UUID companyId, OffsetDateTime since) {
        Map<CustomerNotificationStatus, Long> counts = new EnumMap<>(CustomerNotificationStatus.class);
        for (Object[] row : notifications.countByStatusSince(companyId, since)) {
            counts.put((CustomerNotificationStatus) row[0], ((Number) row[1]).longValue());
        }
        return counts;
    }

    private static Specification<CustomerNotification> matching(UUID companyId, Criteria criteria) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("companyId"), companyId));
            if (criteria.status() != null) {
                predicates.add(cb.equal(root.get("status"), criteria.status()));
            }
            if (criteria.eventType() != null) {
                predicates.add(cb.equal(root.get("eventType"), criteria.eventType()));
            }
            if (criteria.orderId() != null) {
                predicates.add(cb.equal(root.get("orderId"), criteria.orderId()));
            }
            if (criteria.createdFrom() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), criteria.createdFrom()));
            }
            if (criteria.createdBefore() != null) {
                predicates.add(cb.lessThan(root.get("createdAt"), criteria.createdBefore()));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
