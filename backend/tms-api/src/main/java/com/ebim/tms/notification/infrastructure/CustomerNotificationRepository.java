package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.notification.domain.CustomerNotification;
import com.ebim.tms.notification.domain.CustomerNotificationStatus;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Company-scoped reads and the worker's per-row writes of {@link CustomerNotification} (V80). The outbox
 * statements that must not be JPA - the insert-if-absent and the {@code SKIP LOCKED} claim - live in
 * {@link CustomerNotificationOutbox}.
 */
public interface CustomerNotificationRepository
        extends JpaRepository<CustomerNotification, UUID>, JpaSpecificationExecutor<CustomerNotification> {

    Optional<CustomerNotification> findByIdAndCompanyId(UUID id, UUID companyId);

    @Override
    Page<CustomerNotification> findAll(Specification<CustomerNotification> specification, Pageable pageable);

    @Query("""
            select n.status, count(n) from CustomerNotification n
             where n.companyId = :companyId and n.createdAt >= :since
             group by n.status
            """)
    List<Object[]> countByStatusSince(@Param("companyId") UUID companyId, @Param("since") OffsetDateTime since);

    long countByCompanyIdAndStatus(UUID companyId, CustomerNotificationStatus status);
}
