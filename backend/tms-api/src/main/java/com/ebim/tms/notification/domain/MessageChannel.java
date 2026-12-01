package com.ebim.tms.notification.domain;

/**
 * How a customer notification travels (V80, ADR-032). {@code EMAIL} since V86 (ADR-032 addendum): sent
 * through EBIM MailHub as a stored template, never through the phone provider.
 */
public enum MessageChannel {
    WHATSAPP,
    SMS,
    EMAIL;

    /** WhatsApp and SMS go to a phone; email to an address. */
    public boolean isPhone() {
        return this != EMAIL;
    }
}
