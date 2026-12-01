package com.ebim.tms.shared.reference;

import java.util.UUID;

/**
 * Issues a customer tracking link (ADR-029) for a message the notification worker is about to send
 * (V80, ADR-032). Implemented by {@code orders}, which owns {@code tms.tracking_link}.
 *
 * <p>The raw token is returned once, to be put in the message and nowhere else: it is never stored by
 * the caller (ADR-029 T2). A link whose message then fails to leave is unreachable - nobody holds its
 * token - and expires on its own.
 *
 * <p>Runs in the caller's transaction, bound to the caller's company; the company is checked against
 * the order in the query, not trusted.
 */
public interface TrackingLinkIssuerPort {

    /**
     * @return the new link, or empty when the order does not exist in that company
     */
    java.util.Optional<IssuedLink> issueForNotification(UUID companyId, UUID orderId);

    /**
     * @param path the public page path, {@code /t/<token>} - the caller prefixes its public base URL
     */
    record IssuedLink(UUID linkId, String path) {

        @Override
        public String toString() {
            // The path carries the bearer token; a record's default toString would put it in any log
            // line that printed this value.
            return "IssuedLink[linkId=" + linkId + ", path=/t/<redacted>]";
        }
    }
}
