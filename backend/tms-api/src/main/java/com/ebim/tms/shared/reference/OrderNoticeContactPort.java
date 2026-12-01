package com.ebim.tms.shared.reference;

import java.util.Optional;
import java.util.UUID;

/**
 * The consignee's phone named for one order (V80, {@code tms.order_notification_contact}), read by modules
 * other than the one that owns it. Implemented by {@code notification}.
 *
 * <p>The tracking widget (V86, ADR-029 addendum 2) checks the last four digits a customer types against the
 * order's consignee phone - this one when the office named it, else the destination's contact (V75) - the
 * same {@code ORDER_THEN_DESTINATION} rule the notices follow.
 *
 * <p>Runs in the caller's transaction, bound to the caller's company; the company is in the query.
 */
public interface OrderNoticeContactPort {

    /** The phone named for this order, or empty when none was. */
    Optional<String> orderPhone(UUID companyId, UUID orderId);
}
