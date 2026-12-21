package com.ebim.tms.orders.application;

import com.ebim.tms.orders.domain.TrackingLink;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One tracking link as the office sees it in the order drawer (ADR-029). Never the token, never its
 * hash: once generated, a link can be revoked from here but not copied again - a new one is generated.
 *
 * @param createdBy null when TMS issued the link itself, for a customer message (V80)
 * @param state judged against the effective expiry
 * @param expiresAt the effective expiry: the earlier of the hard cap and seven days after the order closed
 */
@DeclaredNullability
public record TrackingLinkView(
        UUID id,
        State state,
        OffsetDateTime createdAt,
        @Nullable UUID createdBy,
        OffsetDateTime expiresAt,
        @Nullable OffsetDateTime revokedAt,
        @Nullable String revokeReason,
        @Nullable OffsetDateTime lastViewedAt,
        long viewCount,
        long version,
        IssuedFor issuedFor) {

    /** Whether the link still opens the page. */
    public enum State {
        ACTIVE,
        EXPIRED,
        REVOKED
    }

    /** Who asked for the link: the office, the notification worker (V80, ADR-032) or the widget (V86). */
    public enum IssuedFor {
        OFFICE,
        CUSTOMER_NOTIFICATION,
        WIDGET
    }

    static TrackingLinkView of(TrackingLink link, OffsetDateTime effectiveExpiry, OffsetDateTime now) {
        State state = link.isRevoked() ? State.REVOKED : effectiveExpiry.isAfter(now) ? State.ACTIVE : State.EXPIRED;
        return new TrackingLinkView(link.id(), state, link.createdAt(), link.createdBy(), effectiveExpiry,
                link.revokedAt(), link.revokeReason(), link.lastViewedAt(), link.viewCount(), link.version(),
                IssuedFor.valueOf(link.issuedFor()));
    }
}
