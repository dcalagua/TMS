package com.ebim.tms.notification.domain;

/** Why a queued customer message was not sent at all (V80, ADR-032). */
public enum SkipReason {
    /** The recipient rule found no phone: neither the order nor the destination has one. */
    NO_RECIPIENT,
    /** The phone on file cannot be turned into an international number. */
    INVALID_PHONE,
    /** The email address on file is not one a notice can be sent to (V86). */
    INVALID_EMAIL,
    /** The customer asked not to be messaged about this order. */
    OPTED_OUT,
    /** The configured provider cannot carry the policy's channel (e.g. SMS through WhatsApp Cloud). */
    CHANNEL_NOT_SUPPORTED,
    /** The policy was switched off between the fact and the send. */
    POLICY_DISABLED
}
