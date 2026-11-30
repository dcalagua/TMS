package com.ebim.tms.shared.geocoding;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * {@code tms.geocoding.provider=NOMINATIM}: the OpenStreetMap geocoder, public or self-hosted.
 *
 * <p><b>Usage policy, enforced rather than documented.</b> The public instance allows one request
 * per second, requires an identifying User-Agent and forbids bulk autocomplete. This adapter
 * serialises its requests behind {@link #throttle()} at {@code minInterval} (never below one second
 * against the public host - see {@link GeocodingProperties.Nominatim}), sends a generic product
 * User-Agent with no personal data, and is only ever called on an explicit action: a person pressing
 * "Ubicar en el mapa" or a bounded bulk batch. A deployment with volume points {@code base-url} at
 * its own instance and lowers the interval.
 *
 * <p><b>Precision</b> comes from Nominatim's {@code place_rank} (30 is a building, 26-27 a street,
 * 16-25 a town or neighbourhood, below that a region); <b>confidence</b> is a fixed weight per
 * precision nudged by the provider's {@code importance}. Neither is a promise - they are what lets a
 * person, or the bulk job, tell a house from the middle of a district.
 *
 * <p>Never throws: a refused, slow or malformed answer is {@link GeocodeResult.Status#UNAVAILABLE},
 * logged at warn without the address (which is tenant data).
 */
public final class NominatimGeocodingAdapter implements GeocodingPort {

    public static final String NAME = "NOMINATIM";

    private static final Logger log = LoggerFactory.getLogger(NominatimGeocodingAdapter.class);

    private final String baseUrl;
    private final String userAgent;
    private final Duration minInterval;
    private final Duration timeout;
    private final String countryCodes;
    private final String acceptLanguage;
    private final HttpClient http;
    private final ObjectMapper json;

    private final Object throttleLock = new Object();
    private long nextAllowedNanos = Long.MIN_VALUE;

    public NominatimGeocodingAdapter(GeocodingProperties.Nominatim settings, HttpClient http, ObjectMapper json) {
        this.baseUrl = settings.baseUrl();
        this.userAgent = settings.userAgent();
        this.minInterval = settings.minInterval();
        this.timeout = settings.timeout();
        this.countryCodes = settings.countryCodes();
        this.acceptLanguage = settings.acceptLanguage();
        this.http = http;
        this.json = json;
    }

    @Override
    public String providerName() {
        return NAME;
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public GeocodeResult geocode(GeocodeQuery query, int limit) {
        if (query == null || !query.isSearchable()) {
            return GeocodeResult.notFound(NAME);
        }
        int bounded = Math.max(1, Math.min(limit, 10));
        try {
            throttle();
            HttpRequest request = HttpRequest.newBuilder(searchUri(query, bounded))
                    .timeout(timeout)
                    .header("User-Agent", userAgent)
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.warn("Nominatim answered HTTP {}; geocoding is unavailable for this request.",
                        response.statusCode());
                return GeocodeResult.unavailable(NAME);
            }
            List<GeocodeCandidate> candidates = parse(response.body(), bounded);
            return candidates.isEmpty() ? GeocodeResult.notFound(NAME) : GeocodeResult.found(NAME, candidates);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return GeocodeResult.unavailable(NAME);
        } catch (IOException | RuntimeException failed) {
            log.warn("Nominatim could not be asked: {}", failed.getClass().getSimpleName());
            return GeocodeResult.unavailable(NAME);
        }
    }

    URI searchUri(GeocodeQuery query, int limit) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("q", query.freeText());
        params.put("format", "jsonv2");
        params.put("addressdetails", "0");
        params.put("limit", String.valueOf(limit));
        params.put("accept-language", acceptLanguage);
        String countries = countryCodes != null ? countryCodes : query.countryCode();
        if (countries != null) {
            params.put("countrycodes", countries);
        }
        String encoded = params.entrySet().stream()
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        return URI.create(baseUrl + "/search?" + encoded);
    }

    private List<GeocodeCandidate> parse(String body, int limit) {
        JsonNode rows = json.readTree(body);
        if (rows == null || !rows.isArray()) {
            return List.of();
        }
        List<GeocodeCandidate> candidates = new ArrayList<>();
        for (JsonNode row : rows) {
            GeocodeCandidate candidate = toCandidate(row);
            if (candidate != null) {
                candidates.add(candidate);
            }
        }
        // Best first: confidence, then finer precision. Stable, so the provider's order breaks ties.
        candidates.sort(Comparator.comparing(GeocodeCandidate::confidence).reversed()
                .thenComparing(GeocodeCandidate::precision));
        return candidates.size() > limit ? candidates.subList(0, limit) : candidates;
    }

    private static GeocodeCandidate toCandidate(JsonNode row) {
        BigDecimal latitude = decimal(row.get("lat"));
        BigDecimal longitude = decimal(row.get("lon"));
        if (latitude == null || longitude == null
                || latitude.abs().compareTo(BigDecimal.valueOf(90)) > 0
                || longitude.abs().compareTo(BigDecimal.valueOf(180)) > 0) {
            // A row that cannot be placed is not half a result; it is dropped.
            return null;
        }
        JsonNode rankNode = row.get("place_rank");
        int rank = rankNode != null && rankNode.isNumber() ? rankNode.asInt() : 0;
        GeoPrecision precision = precisionForRank(rank);
        JsonNode importanceNode = row.get("importance");
        double importance = importanceNode != null && importanceNode.isNumber() ? importanceNode.asDouble() : 0.0;
        JsonNode labelNode = row.get("display_name");
        String label = labelNode != null && labelNode.isString() ? labelNode.stringValue() : null;
        return new GeocodeCandidate(latitude, longitude, label, precision, confidence(precision, importance), NAME);
    }

    /** Nominatim's search rank to the four precision levels (see the class comment). */
    static GeoPrecision precisionForRank(int placeRank) {
        if (placeRank >= 30) {
            return GeoPrecision.ADDRESS;
        }
        if (placeRank >= 26) {
            return GeoPrecision.STREET;
        }
        if (placeRank >= 13) {
            return GeoPrecision.LOCALITY;
        }
        return GeoPrecision.REGION;
    }

    /** A fixed weight per precision, nudged by up to 0.15 by the provider's own importance. */
    static BigDecimal confidence(GeoPrecision precision, double importance) {
        double base = switch (precision) {
            case ADDRESS -> 0.90;
            case STREET -> 0.75;
            case LOCALITY -> 0.45;
            case REGION -> 0.20;
        };
        double bounded = Double.isFinite(importance) ? Math.max(0, Math.min(1, importance)) : 0;
        return BigDecimal.valueOf(base * 0.85 + bounded * 0.15);
    }

    private static BigDecimal decimal(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        try {
            return node.isNumber() ? node.decimalValue() : new BigDecimal(node.asString().trim());
        } catch (NumberFormatException | UnsupportedOperationException malformed) {
            return null;
        }
    }

    /**
     * One request at a time, {@code minInterval} apart. Synchronised across every caller of this
     * instance, which is the whole application: the policy is per client, not per request thread.
     */
    private void throttle() throws InterruptedException {
        if (minInterval.isZero()) {
            return;
        }
        synchronized (throttleLock) {
            long now = System.nanoTime();
            if (nextAllowedNanos != Long.MIN_VALUE && now < nextAllowedNanos) {
                long waitNanos = nextAllowedNanos - now;
                Thread.sleep(waitNanos / 1_000_000, (int) (waitNanos % 1_000_000));
                now = System.nanoTime();
            }
            nextAllowedNanos = now + minInterval.toNanos();
        }
    }
}
