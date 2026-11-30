package com.ebim.tms.shared.geocoding;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code tms.geocoding.*} (ADR-010 addendum). Off by default: with nothing configured the port is
 * {@link DisabledGeocodingAdapter} and every location is placed by hand, exactly as before.
 *
 * <p>Same shape as {@code EvidenceStorageProperties}: a record whose compact constructor turns
 * anything absent or nonsensical into a working default, so a half-written {@code application.yml}
 * degrades instead of failing to start.
 *
 * @param provider       {@code NONE} (default) or {@code NOMINATIM}
 * @param candidateLimit how many candidates a preview offers, 1-10, default 5
 * @param bulkBatchSize  how many locations one "geocode what is missing" call examines, 1-200,
 *                       default 25. Against the public Nominatim (1 request per second) 25 is about
 *                       half a minute, which is what one request can reasonably hold
 * @param nominatim      the Nominatim adapter's settings
 */
@ConfigurationProperties(prefix = "tms.geocoding")
public record GeocodingProperties(Provider provider, Integer candidateLimit, Integer bulkBatchSize,
        Nominatim nominatim) {

    public enum Provider { NONE, NOMINATIM }

    public static final int DEFAULT_CANDIDATE_LIMIT = 5;
    public static final int DEFAULT_BULK_BATCH_SIZE = 25;
    public static final int MAX_BULK_BATCH_SIZE = 200;

    public GeocodingProperties {
        provider = provider == null ? Provider.NONE : provider;
        candidateLimit = candidateLimit == null || candidateLimit < 1 ? DEFAULT_CANDIDATE_LIMIT
                : Math.min(candidateLimit, 10);
        bulkBatchSize = bulkBatchSize == null || bulkBatchSize < 1 ? DEFAULT_BULK_BATCH_SIZE
                : Math.min(bulkBatchSize, MAX_BULK_BATCH_SIZE);
        nominatim = nominatim == null ? new Nominatim(null, null, null, null, null, null) : nominatim;
    }

    /**
     * @param baseUrl        the instance, e.g. {@code http://nominatim.internal:8080} for a
     *                       self-hosted one. Defaults to the public OpenStreetMap instance, which is
     *                       fine for a pilot and not for production volume
     * @param userAgent      sent on every request. Generic on purpose - it names the product, never
     *                       a customer, a user or an e-mail address
     * @param minInterval    the least time between two requests. Never below one second against the
     *                       public instance, whatever is configured: that is its usage policy
     * @param timeout        how long one request may take before the answer is "unavailable"
     * @param countryCodes   optional comma-separated ISO codes ({@code pe,ec}) every search is
     *                       restricted to; when blank, the location's own country is used
     * @param acceptLanguage the language labels come back in, default {@code es}
     */
    public record Nominatim(String baseUrl, String userAgent, Duration minInterval, Duration timeout,
            String countryCodes, String acceptLanguage) {

        public static final String PUBLIC_BASE_URL = "https://nominatim.openstreetmap.org";
        public static final String PUBLIC_HOST = "nominatim.openstreetmap.org";
        public static final String DEFAULT_USER_AGENT = "TMS-by-EBIM/1.0";
        public static final Duration PUBLIC_MIN_INTERVAL = Duration.ofSeconds(1);
        public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(5);

        public Nominatim {
            baseUrl = baseUrl == null || baseUrl.isBlank() ? PUBLIC_BASE_URL : baseUrl.trim().replaceAll("/+$", "");
            userAgent = userAgent == null || userAgent.isBlank() ? DEFAULT_USER_AGENT : userAgent.trim();
            timeout = timeout == null || timeout.isZero() || timeout.isNegative() ? DEFAULT_TIMEOUT : timeout;
            minInterval = minInterval == null || minInterval.isNegative() ? PUBLIC_MIN_INTERVAL : minInterval;
            if (isPublicInstance(baseUrl) && minInterval.compareTo(PUBLIC_MIN_INTERVAL) < 0) {
                minInterval = PUBLIC_MIN_INTERVAL;
            }
            countryCodes = countryCodes == null || countryCodes.isBlank() ? null
                    : countryCodes.replace(" ", "").toLowerCase(java.util.Locale.ROOT);
            acceptLanguage = acceptLanguage == null || acceptLanguage.isBlank() ? "es" : acceptLanguage.trim();
        }

        static boolean isPublicInstance(String baseUrl) {
            try {
                return PUBLIC_HOST.equalsIgnoreCase(URI.create(baseUrl).getHost());
            } catch (IllegalArgumentException malformed) {
                return false;
            }
        }
    }
}
