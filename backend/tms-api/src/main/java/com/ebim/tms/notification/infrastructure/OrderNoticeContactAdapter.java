package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.notification.domain.OrderNotificationContact;
import com.ebim.tms.shared.reference.OrderNoticeContactPort;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link OrderNoticeContactPort} over {@code tms.order_notification_contact} (V80). */
@Component
public class OrderNoticeContactAdapter implements OrderNoticeContactPort {

    private final OrderNotificationContactRepository contacts;

    public OrderNoticeContactAdapter(OrderNotificationContactRepository contacts) {
        this.contacts = contacts;
    }

    @Override
    public Optional<String> orderPhone(UUID companyId, UUID orderId) {
        return contacts.findByOrderIdAndCompanyId(orderId, companyId).map(OrderNotificationContact::phone)
                .filter(phone -> !phone.isBlank());
    }
}
