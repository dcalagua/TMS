package com.ebim.tms.orders.infrastructure;

import com.ebim.tms.orders.domain.OrderReschedule;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Company-scoped persistence for {@link OrderReschedule} (migration V95). Insert and read only: the
 * history is append-only. The batched summary a list needs is {@link OrderAttemptsReader}'s.
 */
public interface OrderRescheduleRepository extends JpaRepository<OrderReschedule, UUID> {

    List<OrderReschedule> findByOrderIdAndCompanyIdOrderByCreatedAtDesc(UUID orderId, UUID companyId);
}
