package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.notification.application.port.OrderNotificationContactStorePort;
import com.ebim.tms.notification.domain.OrderNotificationContact;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link OrderNotificationContactStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class OrderNotificationContactStoreAdapter implements OrderNotificationContactStorePort {

    private final OrderNotificationContactRepository contacts;

    public OrderNotificationContactStoreAdapter(OrderNotificationContactRepository contacts) {
        this.contacts = contacts;
    }

    @Override
    public Optional<OrderNotificationContact> findByOrderIdAndCompanyId(UUID orderId, UUID companyId) {
        return contacts.findByOrderIdAndCompanyId(orderId, companyId);
    }

    @Override
    public OrderNotificationContact saveAndFlush(OrderNotificationContact entity) {
        return contacts.saveAndFlush(entity);
    }
}
