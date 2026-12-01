package com.ebim.tms.orders.domain;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Optional;

/**
 * The web origins a tracking widget may be embedded on (V86, ADR-029 addendum 2), in the exact form a
 * browser sends in {@code Origin}: {@code scheme://host[:port]}, lower case, no path, no trailing slash.
 * HTTPS only, except {@code http://localhost} and {@code http://127.0.0.1} for a shipper testing locally.
 * No wildcards: a CORS allow-list with {@code *} would be no list.
 */
public final class WidgetOrigins {

    private WidgetOrigins() {
    }

    /** The origin in its canonical form, or empty when it cannot be one. */
    public static Optional<String> normalize(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 200 || raw.contains("*")) {
            return Optional.empty();
        }
        URI uri;
        try {
            uri = new URI(raw.trim());
        } catch (URISyntaxException malformed) {
            return Optional.empty();
        }
        String scheme = uri.getScheme() == null ? null : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost() == null ? null : uri.getHost().toLowerCase(Locale.ROOT);
        if (scheme == null || host == null || uri.getUserInfo() != null || uri.getQuery() != null
                || uri.getFragment() != null || (uri.getPath() != null && !uri.getPath().isEmpty()
                        && !"/".equals(uri.getPath()))) {
            return Optional.empty();
        }
        boolean local = "localhost".equals(host) || "127.0.0.1".equals(host);
        if (!"https".equals(scheme) && !("http".equals(scheme) && local)) {
            return Optional.empty();
        }
        int port = uri.getPort();
        boolean defaultPort = port == -1 || ("https".equals(scheme) && port == 443) || ("http".equals(scheme) && port == 80);
        return Optional.of(scheme + "://" + host + (defaultPort ? "" : ":" + port));
    }
}
