package com.ebim.tms.tracking.infrastructure;

import com.ebim.tms.tracking.application.GpsProperties;
import com.ebim.tms.tracking.application.port.GpsProviderClient;
import com.ebim.tms.tracking.domain.GpsProvider;
import com.ebim.tms.tracking.domain.GpsProviderException;
import com.ebim.tms.tracking.domain.GpsProviderException.Kind;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Geotab, through the MyGeotab JSON-RPC API ({@code POST <server>/apiv1}) - V85, ADR-007 addendum.
 *
 * <h2>Session</h2>
 *
 * <p>{@code Authenticate(database, userName, password)} returns a {@code credentials} object (with a
 * {@code sessionId}) and a {@code path}. The session is kept per connection and reused: MyGeotab rate
 * limits Authenticate far more tightly than Get, so logging in on every poll would exhaust it. When a
 * call answers {@code InvalidUserException} the session expired (or the password changed): it is
 * dropped, re-authenticated once, and the call retried once - a second refusal is a real credential
 * problem and surfaces as {@link Kind#AUTH}.
 *
 * <h2>Federation</h2>
 *
 * <p>A database lives on one server of the federation. {@code path} other than {@code "ThisServer"}
 * names that server, and every later call goes there - after {@link GpsEndpointPolicy} has checked it
 * is a Geotab host, since it is data from the network.
 *
 * <h2>Calls</h2>
 *
 * <ul>
 *   <li>{@code Get Device} - the account's devices (id, name, licensePlate) for the mapping screen;</li>
 *   <li>{@code Get DeviceStatusInfo} - the latest position of every device;</li>
 *   <li>{@code Get LogRecord} with {@code search.fromDate} - the GPS log since the last poll, so a
 *       30-second poll interval does not mean a 30-second hole after an outage.</li>
 * </ul>
 *
 * <p>Rate limits: {@code OverLimitException} or HTTP 429 become {@link Kind#RATE_LIMITED}; the poller
 * backs off. Speeds are km/h and bearings degrees already, so normalising is only field naming.
 */
@Component
public class GeotabGpsClient implements GpsProviderClient {

    static final String THIS_SERVER = "ThisServer";
    private static final String VENDOR = "Geotab";
    private static final int RESULTS_LIMIT = 5000;
    private static final DateTimeFormatter GEOTAB_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'");

    private final GpsEndpointPolicy policy;
    private final ObjectMapper json;
    private final GpsHttp http;
    private final ConcurrentMap<UUID, Session> sessions = new ConcurrentHashMap<>();

    public GeotabGpsClient(GpsEndpointPolicy policy, ObjectMapper json, GpsProperties properties) {
        this.policy = policy;
        this.json = json;
        this.http = new GpsHttp(properties.requestTimeout());
    }

    @Override
    public GpsProvider provider() {
        return GpsProvider.GEOTAB;
    }

    @Override
    public List<Device> listDevices(Account account) {
        ObjectNode params = json.createObjectNode();
        params.put("typeName", "Device");
        params.put("resultsLimit", RESULTS_LIMIT);
        List<Device> devices = new ArrayList<>();
        for (JsonNode row : call(account, params)) {
            String id = text(row.path("id"));
            if (id != null) {
                devices.add(new Device(id, text(row.path("name")), text(row.path("licensePlate"))));
            }
        }
        return devices;
    }

    @Override
    public List<Fix> fetchPositions(Account account, OffsetDateTime since) {
        List<Fix> fixes = new ArrayList<>();
        ObjectNode statuses = json.createObjectNode();
        statuses.put("typeName", "DeviceStatusInfo");
        statuses.put("resultsLimit", RESULTS_LIMIT);
        for (JsonNode row : call(account, statuses)) {
            fix(row, row.path("bearing")).ifPresent(fixes::add);
        }
        if (since != null) {
            ObjectNode logs = json.createObjectNode();
            logs.put("typeName", "LogRecord");
            logs.put("resultsLimit", RESULTS_LIMIT);
            logs.putObject("search").put("fromDate", GEOTAB_TIME.format(since.withOffsetSameInstant(ZoneOffset.UTC)));
            for (JsonNode row : call(account, logs)) {
                fix(row, null).ifPresent(fixes::add);
            }
        }
        return fixes;
    }

    /** One authenticated {@code Get}, with the single re-authentication InvalidUserException earns. */
    private JsonNode call(Account account, ObjectNode getParams) {
        Session session = session(account);
        try {
            return get(session, getParams);
        } catch (InvalidUser expired) {
            sessions.remove(account.connectionId());
            Session fresh = session(account);
            try {
                return get(fresh, getParams);
            } catch (InvalidUser again) {
                sessions.remove(account.connectionId());
                throw new GpsProviderException(Kind.AUTH, "Geotab refused the session right after a new login "
                        + "(InvalidUserException).");
            }
        }
    }

    private JsonNode get(Session session, ObjectNode getParams) {
        ObjectNode params = getParams.deepCopy();
        params.set("credentials", session.credentials());
        JsonNode result = rpc(session.server(), "Get", params);
        return result.isArray() ? result : json.createArrayNode();
    }

    private Session session(Account account) {
        String fingerprint = fingerprint(account);
        Session cached = sessions.get(account.connectionId());
        if (cached != null && cached.fingerprint().equals(fingerprint)) {
            return cached;
        }
        String database = account.secret("database");
        String userName = account.secret("userName");
        String secret = account.secret("password");
        if (database == null || userName == null || secret == null) {
            throw new GpsProviderException(Kind.AUTH, "The Geotab connection needs a database, a user and a "
                    + "password.");
        }
        String server = policy.require(account.endpointUrl(), GpsProvider.GEOTAB);
        ObjectNode params = json.createObjectNode();
        params.put("database", database);
        params.put("userName", userName);
        params.put("password", secret);
        JsonNode result;
        try {
            result = rpc(server, "Authenticate", params);
        } catch (InvalidUser refused) {
            throw new GpsProviderException(Kind.AUTH, "Geotab refused the user, password or database "
                    + "(InvalidUserException).");
        }
        JsonNode credentials = result.path("credentials");
        if (!credentials.isObject() || text(credentials.path("sessionId")) == null) {
            throw new GpsProviderException(Kind.UNAVAILABLE, "Geotab answered Authenticate without a session.");
        }
        String path = text(result.path("path"));
        String target = path == null || THIS_SERVER.equalsIgnoreCase(path) ? server : policy.geotabRedirect(server, path);
        Session session = new Session(fingerprint, target, (ObjectNode) credentials);
        sessions.put(account.connectionId(), session);
        return session;
    }

    private JsonNode rpc(String server, String method, ObjectNode params) {
        ObjectNode request = json.createObjectNode();
        request.put("method", method);
        request.set("params", params);
        String body = http.postJson(server + "/apiv1", json.writeValueAsString(request), VENDOR);
        JsonNode answer;
        try {
            answer = json.readTree(body);
        } catch (JacksonException malformed) {
            throw new GpsProviderException(Kind.UNAVAILABLE, "Geotab answered something that is not JSON.");
        }
        JsonNode error = answer.path("error");
        if (!error.isMissingNode() && !error.isNull()) {
            String type = errorType(error);
            String message = text(error.path("message"));
            if ("InvalidUserException".equals(type)) {
                throw new InvalidUser();
            }
            if ("OverLimitException".equals(type)) {
                throw new GpsProviderException(Kind.RATE_LIMITED, "Geotab rate limit reached (OverLimitException).");
            }
            throw new GpsProviderException(Kind.UNAVAILABLE, "Geotab error " + (type == null ? "" : type + ": ")
                    + (message == null ? "unknown" : abbreviate(message)));
        }
        return answer.path("result");
    }

    /** MyGeotab names the exception in {@code errors[0].name} and, in newer versions, {@code data.type}. */
    private static String errorType(JsonNode error) {
        String type = text(error.path("data").path("type"));
        if (type != null) {
            return type;
        }
        JsonNode errors = error.path("errors");
        return errors.isArray() && !errors.isEmpty() ? text(errors.get(0).path("name")) : null;
    }

    private java.util.Optional<Fix> fix(JsonNode row, JsonNode bearing) {
        String deviceId = text(row.path("device").path("id"));
        BigDecimal latitude = number(row.path("latitude"));
        BigDecimal longitude = number(row.path("longitude"));
        OffsetDateTime at = time(text(row.path("dateTime")));
        if (deviceId == null || latitude == null || longitude == null || at == null
                || (latitude.signum() == 0 && longitude.signum() == 0)) {
            // 0,0 is Geotab's "no fix yet", not a truck in the Gulf of Guinea.
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(new Fix(deviceId, at, latitude, longitude, number(row.path("speed")),
                bearing == null ? null : number(bearing)));
    }

    private static OffsetDateTime time(String value) {
        if (value == null) {
            return null;
        }
        try {
            return OffsetDateTime.parse(value);
        } catch (DateTimeParseException malformed) {
            return null;
        }
    }

    private static BigDecimal number(JsonNode node) {
        return node != null && node.isNumber() ? node.decimalValue() : null;
    }

    private static String text(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String value = node.asString();
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String abbreviate(String message) {
        return message.length() > 200 ? message.substring(0, 200) + "..." : message;
    }

    /** Changes whenever the endpoint or the credential does, so an edited connection logs in again. */
    private static String fingerprint(Account account) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String part : new String[] {account.endpointUrl(), account.secret("database"),
                    account.secret("userName"), account.secret("password")}) {
                digest.update(String.valueOf(part).getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** Package-private for tests: drop every cached session. */
    void forgetSessions() {
        sessions.clear();
    }

    private record Session(String fingerprint, String server, ObjectNode credentials) {
    }

    /** InvalidUserException, kept apart from the public kinds because it triggers one re-login. */
    private static final class InvalidUser extends RuntimeException {
        InvalidUser() {
            super("InvalidUserException", null, false, false);
        }
    }
}
