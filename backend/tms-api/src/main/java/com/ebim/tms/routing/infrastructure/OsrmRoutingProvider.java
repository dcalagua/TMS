package com.ebim.tms.routing.infrastructure;

import com.ebim.tms.routing.domain.TravelEstimateRow;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.RouteGeometryPort.RouteGeometry;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.RoutingSource;
import com.ebim.tms.shared.reference.TravelEstimate;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Road distance and driving time from an OSRM server (ADR-010 addendum). Active only with
 * {@code tms.routing.provider=OSRM}; the default, {@code GEODESIC}, creates no bean and changes
 * nothing.
 *
 * <p><b>Why OSRM first.</b> It is the routing engine a deployment can run next to the database with
 * a public OpenStreetMap extract (Peru, Ecuador) and no API key: no per-request cost, no tenant
 * coordinates leaving the deployment, and an N x N {@code /table} that answers a 50-stop matrix in
 * one request - which is what the route optimiser needs. How to run it is in ADR-010's addendum.
 *
 * <p><b>Two endpoints.</b> {@code /route/v1/{profile}} for one leg, {@code /table/v1/{profile}} with
 * {@code annotations=duration,distance} for a matrix, split into blocks that fit the server's
 * {@code --max-table-size}. Distances come back in metres and durations in seconds; they are kept
 * as kilometres to three decimals and whole minutes rounded <em>up</em>, the same rounding the
 * local estimator uses, so a schedule is never optimistic by construction.
 *
 * <p><b>Provenance.</b> Every answer is {@link RoutingSource#PROVIDER} under the name
 * {@code OSRM_<PROFILE>}, which is also part of the cache key: switching from the straight-line
 * estimator to OSRM serves no straight-line figure as a road one, and the old rows simply expire.
 * A leg OSRM cannot route ({@code NoRoute}, a null cell) is left out, and {@code RoutingService}
 * answers it with the local estimate marked {@code FALLBACK}.
 */
@Component
@ConditionalOnProperty(prefix = "tms.routing", name = "provider", havingValue = "OSRM")
public class OsrmRoutingProvider extends RemoteRoutingProviderSupport {

    private static final Logger log = LoggerFactory.getLogger(OsrmRoutingProvider.class);

    private static final BigDecimal METRES_PER_KM = BigDecimal.valueOf(1000);

    /** The most points a road line is drawn through (ADR-045). */
    static final int MAX_GEOMETRY_WAYPOINTS = 100;

    private final OsrmRoutingProperties properties;
    private final HttpClient http;
    private final ObjectMapper json;
    private final Clock clock;
    private final String name;

    public OsrmRoutingProvider(OsrmRoutingProperties properties, ObjectMapper json, Clock clock) {
        super(properties.failureThreshold(), properties.cooldown(), clock);
        this.properties = properties;
        this.http = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        this.json = json;
        this.clock = clock;
        this.name = "OSRM_" + properties.profile().toUpperCase(Locale.ROOT);
        if (properties.baseUrl() == null) {
            log.warn("tms.routing.provider is OSRM but tms.routing.osrm.base-url is not set "
                    + "(TMS_ROUTING_OSRM_BASE_URL); every distance stays a straight-line estimate.");
        } else {
            log.info("Routing: OSRM at {} (profile {}, table blocks of {} locations)",
                    URI.create(properties.baseUrl()).getHost(), properties.profile(), properties.maxTableLocations());
        }
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    protected boolean isConfigured() {
        return properties.baseUrl() != null;
    }

    @Override
    protected Optional<TravelEstimate> fetchRoute(GeoPoint origin, GeoPoint destination)
            throws IOException, InterruptedException {
        URI uri = URI.create(properties.baseUrl() + "/route/v1/" + properties.profile() + "/"
                + coordinate(origin) + ";" + coordinate(destination)
                + "?overview=false&alternatives=false&steps=false");
        JsonNode body = get(uri, properties.requestTimeout());
        if (body == null) {
            return Optional.empty();
        }
        JsonNode routes = body.get("routes");
        if (routes == null || !routes.isArray() || routes.isEmpty()) {
            return Optional.empty();
        }
        JsonNode route = routes.get(0);
        return estimate(route.get("distance"), route.get("duration"));
    }

    /**
     * The street line through the waypoints, for the driver's map (ADR-045):
     * {@code /route/v1/{profile}/{lon,lat;...}?overview=simplified&geometries=polyline6}. Simplified,
     * because a phone draws a line, not a survey; polyline6 because it is OSRM's most precise encoding and
     * a string the app decodes in a few lines. More than {@link #MAX_GEOMETRY_WAYPOINTS} points is
     * not asked for (OSRM's default {@code --max-viaroute-size} is 500, and a trip that long is not drawn
     * on a phone): empty, and the map draws straight lines.
     */
    @Override
    protected Optional<RouteGeometry> fetchGeometry(List<GeoPoint> waypoints) throws IOException, InterruptedException {
        if (waypoints.size() > MAX_GEOMETRY_WAYPOINTS || waypoints.stream().anyMatch(point -> point == null)) {
            return Optional.empty();
        }
        String path = waypoints.stream().map(OsrmRoutingProvider::coordinate).collect(Collectors.joining(";"));
        URI uri = URI.create(properties.baseUrl() + "/route/v1/" + properties.profile() + "/" + path
                + "?overview=simplified&geometries=polyline6&alternatives=false&steps=false");
        JsonNode body = get(uri, properties.requestTimeout());
        if (body == null) {
            return Optional.empty();
        }
        JsonNode routes = body.get("routes");
        if (routes == null || !routes.isArray() || routes.isEmpty()) {
            return Optional.empty();
        }
        JsonNode geometry = routes.get(0).get("geometry");
        if (geometry == null || !geometry.isString() || geometry.asString().isEmpty()) {
            // An object here would be GeoJSON - not what was asked for. Better no line than a wrong one.
            return Optional.empty();
        }
        return Optional.of(new RouteGeometry(geometry.asString(), 6, name));
    }

    @Override
    protected Map<RoutingPort.Leg, TravelEstimate> fetchMatrix(List<GeoPoint> origins, List<GeoPoint> destinations)
            throws IOException, InterruptedException {
        List<GeoPoint> sources = distinct(origins);
        List<GeoPoint> targets = distinct(destinations);
        // Each block sends its sources and its targets as separate coordinates, so a block of a
        // sources and b targets costs a + b of the server's table size.
        int half = Math.max(1, properties.maxTableLocations() / 2);
        Map<RoutingPort.Leg, TravelEstimate> answers = new LinkedHashMap<>();
        for (int i = 0; i < sources.size(); i += half) {
            List<GeoPoint> sourceBlock = sources.subList(i, Math.min(i + half, sources.size()));
            for (int j = 0; j < targets.size(); j += half) {
                List<GeoPoint> targetBlock = targets.subList(j, Math.min(j + half, targets.size()));
                answers.putAll(table(sourceBlock, targetBlock));
            }
        }
        return answers;
    }

    private Map<RoutingPort.Leg, TravelEstimate> table(List<GeoPoint> sources, List<GeoPoint> targets)
            throws IOException, InterruptedException {
        List<GeoPoint> coordinates = new ArrayList<>(sources);
        coordinates.addAll(targets);
        String path = coordinates.stream().map(OsrmRoutingProvider::coordinate).collect(Collectors.joining(";"));
        String sourceIndexes = indexes(0, sources.size());
        String targetIndexes = indexes(sources.size(), targets.size());
        URI uri = URI.create(properties.baseUrl() + "/table/v1/" + properties.profile() + "/" + path
                + "?sources=" + sourceIndexes + "&destinations=" + targetIndexes
                + "&annotations=duration,distance");
        JsonNode body = get(uri, properties.matrixTimeout());
        Map<RoutingPort.Leg, TravelEstimate> answers = new LinkedHashMap<>();
        if (body == null) {
            return answers;
        }
        JsonNode durations = body.get("durations");
        JsonNode distances = body.get("distances");
        if (durations == null || distances == null || !durations.isArray() || !distances.isArray()) {
            // An OSRM older than 5.17 answers durations only; without distances there is no road
            // figure to give, and the local estimate is more honest than a duration without one.
            throw new IOException("OSRM table answered without distances");
        }
        for (int s = 0; s < sources.size(); s++) {
            JsonNode durationRow = durations.get(s);
            JsonNode distanceRow = distances.get(s);
            if (durationRow == null || distanceRow == null) {
                continue;
            }
            for (int t = 0; t < targets.size(); t++) {
                GeoPoint origin = sources.get(s);
                GeoPoint destination = targets.get(t);
                if (origin.sameAs(destination)) {
                    continue;
                }
                estimate(distanceRow.get(t), durationRow.get(t))
                        .ifPresent(answer -> answers.put(new RoutingPort.Leg(origin, destination), answer));
            }
        }
        return answers;
    }

    /**
     * GETs and parses. Null for OSRM's "no road" answers ({@code NoRoute}, {@code NoTable},
     * {@code NoSegment}), which are answers rather than failures; an exception for everything else
     * that is not {@code Ok}.
     */
    private JsonNode get(URI uri, Duration timeout) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .header("Accept", "application/json")
                .header("User-Agent", "TMS-by-EBIM/1.0")
                .GET()
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        JsonNode body;
        try {
            body = json.readTree(response.body());
        } catch (RuntimeException malformed) {
            throw new IOException("OSRM answered HTTP " + response.statusCode() + " with a body that is not JSON");
        }
        String code = body != null && body.get("code") != null ? body.get("code").asString() : "";
        if ("Ok".equals(code) && response.statusCode() == 200) {
            return body;
        }
        if ("NoRoute".equals(code) || "NoTable".equals(code) || "NoSegment".equals(code)) {
            return null;
        }
        throw new IOException("OSRM answered HTTP " + response.statusCode() + " code " + code);
    }

    private Optional<TravelEstimate> estimate(JsonNode distanceMetres, JsonNode durationSeconds) {
        if (distanceMetres == null || durationSeconds == null
                || !distanceMetres.isNumber() || !durationSeconds.isNumber()) {
            return Optional.empty();
        }
        double metres = distanceMetres.asDouble();
        double seconds = durationSeconds.asDouble();
        if (!Double.isFinite(metres) || !Double.isFinite(seconds) || metres < 0 || seconds < 0) {
            return Optional.empty();
        }
        BigDecimal km = BigDecimal.valueOf(metres).divide(METRES_PER_KM, 3, RoundingMode.HALF_UP);
        // Up, never to nearest: a schedule built from times rounded down is systematically late.
        long minutes = (long) Math.ceil(seconds / 60.0);
        return Optional.of(TravelEstimate.computed(km, Duration.ofMinutes(minutes), name, RoutingSource.PROVIDER,
                OffsetDateTime.now(clock).truncatedTo(TravelEstimateRow.STORED_PRECISION)));
    }

    /** OSRM wants longitude first. Plain strings, so no locale decides the decimal separator. */
    static String coordinate(GeoPoint point) {
        return point.longitude().stripTrailingZeros().toPlainString() + ","
                + point.latitude().stripTrailingZeros().toPlainString();
    }

    private static String indexes(int from, int count) {
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                joined.append(';');
            }
            joined.append(from + i);
        }
        return joined.toString();
    }

    private static List<GeoPoint> distinct(List<GeoPoint> points) {
        List<GeoPoint> unique = new ArrayList<>();
        for (GeoPoint point : new LinkedHashSet<>(points)) {
            if (point != null) {
                unique.add(point);
            }
        }
        return unique;
    }
}
