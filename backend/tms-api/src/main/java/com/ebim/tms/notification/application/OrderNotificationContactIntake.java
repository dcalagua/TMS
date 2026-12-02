package com.ebim.tms.notification.application;

import com.ebim.tms.notification.domain.OrderNotificationContact;
import com.ebim.tms.notification.domain.PhoneNumbers;
import com.ebim.tms.notification.infrastructure.OrderNotificationContactRepository;
import com.ebim.tms.shared.reference.OrderNotificationContactPort;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.settings.CompanySettingsPort;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code notification}'s implementation of {@link OrderNotificationContactPort}: the phone an order
 * connector read off a shop order becomes the order's notice contact (V80), unless a contact row exists.
 *
 * <p>Fill-only by design. The row may hold an office user's correction or an opt-out, and a machine that
 * re-sends the same order every time the shop edits it must not undo either. The phone is kept only when
 * it can be turned into an E.164 number in the company's default country - a value no message could be
 * sent to is worse than none, because it hides the destination's contact (V75) from the recipient rule.
 */
@Service
public class OrderNotificationContactIntake implements OrderNotificationContactPort {

    private final OrderNotificationContactRepository contacts;
    private final CompanySettingsPort settings;
    private final Clock clock;

    public OrderNotificationContactIntake(OrderNotificationContactRepository contacts, CompanySettingsPort settings,
            Clock clock) {
        this.contacts = contacts;
        this.settings = settings;
        this.clock = clock;
    }

    @Override
    @Transactional
    public boolean recordConsigneePhoneIfAbsent(CompanyScope scope, UUID orderId, String phone) {
        if (phone == null || phone.isBlank() || phone.strip().length() > OrderNotificationContact.MAX_PHONE_LENGTH) {
            return false;
        }
        if (PhoneNumbers.toE164(phone, settings.settingsOf(scope.companyId()).defaultCountry()).isEmpty()) {
            return false;
        }
        if (contacts.findByOrderIdAndCompanyId(orderId, scope.companyId()).isPresent()) {
            return false;
        }
        OrderNotificationContact contact = new OrderNotificationContact(orderId, scope.companyId());
        // No app_user: the connector is a machine (V80 allows a null updated_by).
        contact.update(phone.strip(), false, null, OffsetDateTime.now(clock));
        contacts.saveAndFlush(contact);
        return true;
    }

    /** V95 (ADR-043): the redelivery order inherits its original's contact and opt-out, never overwriting one. */
    @Override
    @Transactional
    public boolean copyContact(CompanyScope scope, UUID fromOrderId, UUID toOrderId, UUID actorId) {
        OrderNotificationContact source = contacts.findByOrderIdAndCompanyId(fromOrderId, scope.companyId())
                .orElse(null);
        if (source == null || contacts.findByOrderIdAndCompanyId(toOrderId, scope.companyId()).isPresent()) {
            return false;
        }
        OrderNotificationContact copy = new OrderNotificationContact(toOrderId, scope.companyId());
        copy.update(source.phone(), source.contactEmail(), source.optedOut(), actorId, OffsetDateTime.now(clock));
        contacts.saveAndFlush(copy);
        return true;
    }
}
