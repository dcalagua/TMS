package com.ebim.tms.shared.reference;

import com.ebim.tms.shared.security.CompanyScope;
import java.util.UUID;

/**
 * The consignee's phone for customer notices (V80 {@code tms.order_notification_contact}), written by a
 * machine that knows it - an order connector reading it off a Shopify, WooCommerce or Odoo order
 * (ADR-038) - without depending on {@code com.ebim.tms.notification}.
 *
 * <p>Fill-only: an office user's own entry, and above all an opt-out, always win. The connector names the
 * phone the shop collected; it never overwrites what a person decided about this order.
 */
public interface OrderNotificationContactPort {

    /**
     * Records {@code phone} as the order's notice contact when the order has no contact row yet, in the
     * caller's transaction.
     *
     * @return true when a row was written, false when one already existed or the phone is unusable
     */
    boolean recordConsigneePhoneIfAbsent(CompanyScope scope, UUID orderId, String phone);

    /**
     * Copies the notice contact of {@code fromOrderId} - phone, e-mail and opt-out - to {@code toOrderId}
     * when the source has one and the target has none, in the caller's transaction. «Reeditar» (V95,
     * ADR-043) uses it so the redelivery order reaches the same person, and keeps an opt-out.
     *
     * @return true when a row was written
     */
    default boolean copyContact(CompanyScope scope, UUID fromOrderId, UUID toOrderId, UUID actorId) {
        return false;
    }
}
