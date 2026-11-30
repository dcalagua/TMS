package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.notification.domain.OrderNotificationContact;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Company-scoped persistence for {@link OrderNotificationContact} (V80). */
public interface OrderNotificationContactRepository extends JpaRepository<OrderNotificationContact, UUID> {

    Optional<OrderNotificationContact> findByOrderIdAndCompanyId(UUID orderId, UUID companyId);
}
