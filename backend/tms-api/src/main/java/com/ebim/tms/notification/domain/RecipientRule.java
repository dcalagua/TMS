package com.ebim.tms.notification.domain;

/**
 * Whose phone a customer notification goes to (V80, ADR-032).
 *
 * <ul>
 *   <li>{@code DESTINATION_CONTACT} - the delivery contact of the destination (V75,
 *       {@code tms.location.contact_phone}).</li>
 *   <li>{@code ORDER_CONTACT} - the consignee named for this one order
 *       ({@code tms.order_notification_contact.phone}).</li>
 *   <li>{@code ORDER_THEN_DESTINATION} - the order's consignee when there is one, else the
 *       destination's contact. The default: an order-level phone is the more specific statement.</li>
 * </ul>
 */
public enum RecipientRule {
    DESTINATION_CONTACT,
    ORDER_CONTACT,
    ORDER_THEN_DESTINATION;

    /** The phone this rule picks, or null when the rule finds none. */
    public String pick(String orderPhone, String destinationPhone) {
        return switch (this) {
            case DESTINATION_CONTACT -> blankToNull(destinationPhone);
            case ORDER_CONTACT -> blankToNull(orderPhone);
            case ORDER_THEN_DESTINATION -> blankToNull(orderPhone) != null ? blankToNull(orderPhone)
                    : blankToNull(destinationPhone);
        };
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
