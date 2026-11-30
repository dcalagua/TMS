package com.ebim.tms.tracking.domain;

import java.time.Duration;

/**
 * Why a vendor call failed, in the three ways the poller treats differently (V85).
 *
 * <ul>
 *   <li>{@link Kind#AUTH} - the credential is wrong or was revoked. Retrying with the same one is
 *       pointless; the administrator must fix it, so it is what the screen shows first.</li>
 *   <li>{@link Kind#RATE_LIMITED} - the vendor's quota (Geotab {@code OverLimitException}, Wialon
 *       error 1003, HTTP 429). Backed off, honouring {@link #retryAfter()} when the vendor said.</li>
 *   <li>{@link Kind#UNAVAILABLE} - timeouts, 5xx, malformed answers, a refused endpoint.</li>
 * </ul>
 *
 * <p>The message is written for an administrator and must never contain a credential.
 */
public class GpsProviderException extends RuntimeException {

    public enum Kind { AUTH, RATE_LIMITED, UNAVAILABLE }

    private final Kind kind;
    private final transient Duration retryAfter;

    public GpsProviderException(Kind kind, String message) {
        this(kind, message, null, null);
    }

    public GpsProviderException(Kind kind, String message, Duration retryAfter, Throwable cause) {
        super(message, cause);
        this.kind = kind;
        this.retryAfter = retryAfter;
    }

    public Kind kind() {
        return kind;
    }

    /** The vendor's own back-off hint, or null. */
    public Duration retryAfter() {
        return retryAfter;
    }
}
