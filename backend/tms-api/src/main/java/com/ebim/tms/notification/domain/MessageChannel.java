package com.ebim.tms.notification.domain;

/** How a customer notification travels (V80, ADR-032). Email is deliberately absent - see ADR-032. */
public enum MessageChannel {
    WHATSAPP,
    SMS
}
