package com.ebim.tms.orders.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;

/**
 * A successful tracking widget lookup (V86, ADR-029 addendum 2): a short-lived tracking link for the order
 * and what it shows right now - exactly {@link PublicTrackingView}, nothing more. The widget page refreshes
 * through {@code GET /public/tracking/{token}} with the token, like any tracking link.
 *
 * @param trackingToken the bearer token of the new link (minutes long)
 * @param trackingPath {@code /t/<token>}, the public page of the same link
 */
@DeclaredNullability
public record PublicWidgetLookupView(String trackingToken, String trackingPath, PublicTrackingView tracking) {

    @Override
    public String toString() {
        return "PublicWidgetLookupView[trackingToken=<redacted>]";
    }
}
