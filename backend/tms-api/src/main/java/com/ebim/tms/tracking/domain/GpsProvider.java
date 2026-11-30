package com.ebim.tms.tracking.domain;

/**
 * The telematics vendors TMS speaks to (V85, ADR-007 addendum).
 *
 * <p>Two shapes, as ADR-007 predicted. {@link #GEOTAB} and {@link #WIALON} are <em>polled</em>: TMS
 * holds the account's credential and asks for the fleet's positions on a schedule
 * ({@code GpsPollingService}). {@link #GENERIC_WEBHOOK} is <em>pushed</em>: any other vendor (Sitrack,
 * Wisetrack, Tracktec, Drivetech, a customer's middleware) posts signed positions to its connection's
 * own URL. Adding a polled vendor is one {@link GpsProviderClient} implementation and one constant.
 */
public enum GpsProvider {

    /** MyGeotab JSON-RPC ({@code /apiv1}): Authenticate, then Get DeviceStatusInfo / LogRecord / Device. */
    GEOTAB("geotab", true),

    /** Wialon (Gurtam) Remote API ({@code /wialon/ajax.html}): token/login, then core/search_items. */
    WIALON("wialon", true),

    /** Any vendor that can POST: HMAC-signed, normalised or mapped JSON, per-connection secret. */
    GENERIC_WEBHOOK("gps-webhook", false);

    private final String defaultSlug;
    private final boolean polled;

    GpsProvider(String defaultSlug, boolean polled) {
        this.defaultSlug = defaultSlug;
        this.polled = polled;
    }

    /** The {@code tracking_position.provider} slug used when a connection does not name its own. */
    public String defaultSlug() {
        return defaultSlug;
    }

    public boolean polled() {
        return polled;
    }
}
