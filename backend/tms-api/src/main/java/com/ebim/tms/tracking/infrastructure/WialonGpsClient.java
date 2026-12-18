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
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Wialon (Gurtam), through the Remote API ({@code <host>/wialon/ajax.html?svc=...}) - V85, ADR-007
 * addendum. Many Latin American "GPS" companies resell Wialon under their own brand, so one adapter
 * reaches a large part of the region's fleets; {@code endpointUrl} is the reseller's host (Wialon
 * Local) or Gurtam's hosting ({@code hst-api.wialon.com}).
 *
 * <h2>Session</h2>
 *
 * <p>{@code token/login} with the account's API token returns {@code eid}, the session id, sent as
 * {@code sid} on every later call. A session dies after about five minutes without a request, so the
 * adapter keeps the session per connection with its last use: past {@code tms.gps.wialon.session-idle}
 * it sends {@code avl_evts} (Wialon's keep-alive) before using it; when Wialon answers {@code error 1}
 * ("invalid session") - to the keep-alive or to a real call - the adapter logs in again once and
 * retries once.
 *
 * <h2>Positions</h2>
 *
 * <p>{@code core/search_items} over {@code avl_unit} with flags {@code 0x1} (base: id, name) +
 * {@code 0x400} (last message and position: {@code pos.t, y, x, s, c}). The API reports the last
 * position per unit, not a history, so there is no backfill for Wialon: a poll interval of 60 s is a
 * point a minute, which is the intake's sampling floor anyway. Devices are listed with flag
 * {@code 0x800000} too (profile fields), where a unit's {@code registration_plate} lives.
 *
 * <p>Errors: 1003 ("only one request at a time") and HTTP 429 are {@link Kind#RATE_LIMITED}; 4, 7 and 8
 * at login, and 7 later, are {@link Kind#AUTH}; anything else is {@link Kind#UNAVAILABLE}.
 */
@Component
public class WialonGpsClient implements GpsProviderClient {

    static final int FLAG_BASE = 0x1;
    static final int FLAG_LAST_POSITION = 0x400;
    static final int FLAG_PROFILE_FIELDS = 0x800000;
    private static final String VENDOR = "Wialon";
    private static final int INVALID_SESSION = 1;

    private final GpsEndpointPolicy policy;
    private final ObjectMapper json;
    private final GpsHttp http;
    private final Duration sessionIdle;
    private final Clock clock;
    private final ConcurrentMap<UUID, Session> sessions = new ConcurrentHashMap<>();

    public WialonGpsClient(GpsEndpointPolicy policy, ObjectMapper json, GpsProperties properties, Clock clock) {
        this.policy = policy;
        this.json = json;
        this.http = new GpsHttp(properties.requestTimeout());
        this.sessionIdle = properties.wialon().sessionIdle();
        this.clock = clock;
    }

    @Override
    public GpsProvider provider() {
        return GpsProvider.WIALON;
    }

    @Override
    public List<Device> listDevices(Account account) {
        List<Device> devices = new ArrayList<>();
        for (JsonNode unit : units(account, FLAG_BASE | FLAG_LAST_POSITION | FLAG_PROFILE_FIELDS)) {
            String id = text(unit.path("id"));
            if (id != null) {
                devices.add(new Device(id, text(unit.path("nm")), plate(unit.path("pflds"))));
            }
        }
        return devices;
    }

    @Override
    public List<Fix> fetchPositions(Account account, OffsetDateTime since) {
        List<Fix> fixes = new ArrayList<>();
        for (JsonNode unit : units(account, FLAG_BASE | FLAG_LAST_POSITION)) {
            String id = text(unit.path("id"));
            JsonNode pos = unit.path("pos");
            if (id == null || !pos.isObject() || !pos.path("t").isNumber() || !pos.path("y").isNumber()
                    || !pos.path("x").isNumber()) {
                continue;
            }
            OffsetDateTime at = OffsetDateTime.ofInstant(Instant.ofEpochSecond(pos.path("t").asLong()), ZoneOffset.UTC);
            fixes.add(new Fix(id, at, pos.path("y").decimalValue(), pos.path("x").decimalValue(),
                    number(pos.path("s")), number(pos.path("c"))));
        }
        return fixes;
    }

    private JsonNode units(Account account, int flags) {
        ObjectNode spec = json.createObjectNode();
        spec.put("itemsType", "avl_unit");
        spec.put("propName", "sys_name");
        spec.put("propValueMask", "*");
        spec.put("sortType", "sys_name");
        ObjectNode params = json.createObjectNode();
        params.set("spec", spec);
        params.put("force", 1);
        params.put("flags", flags);
        params.put("from", 0);
        params.put("to", 0);
        JsonNode result = authenticated(account, "core/search_items", params);
        JsonNode items = result.path("items");
        return items.isArray() ? items : json.createArrayNode();
    }

    private JsonNode authenticated(Account account, String service, ObjectNode params) {
        Session session = session(account);
        try {
            return call(session.base(), service, params, session.sid());
        } catch (InvalidSession expired) {
            sessions.remove(account.connectionId());
            Session fresh = session(account);
            try {
                return call(fresh.base(), service, params, fresh.sid());
            } catch (InvalidSession again) {
                sessions.remove(account.connectionId());
                throw new GpsProviderException(Kind.AUTH, "Wialon refused the session right after a new login.");
            }
        } finally {
            Session current = sessions.get(account.connectionId());
            if (current != null) {
                sessions.put(account.connectionId(), current.touched(clock.instant()));
            }
        }
    }

    private Session session(Account account) {
        String fingerprint = fingerprint(account);
        Session cached = sessions.get(account.connectionId());
        if (cached != null && cached.fingerprint().equals(fingerprint)) {
            if (Duration.between(cached.lastUsed(), clock.instant()).compareTo(sessionIdle) < 0) {
                return cached;
            }
            if (keepAlive(cached)) {
                Session alive = cached.touched(clock.instant());
                sessions.put(account.connectionId(), alive);
                return alive;
            }
            sessions.remove(account.connectionId());
        }
        return login(account, fingerprint);
    }

    /** {@code avl_evts}: Wialon's keep-alive. False when the session is already gone. */
    boolean keepAlive(Session session) {
        try {
            call(session.base(), "avl_evts", null, session.sid());
            return true;
        } catch (InvalidSession expired) {
            return false;
        }
    }

    private Session login(Account account, String fingerprint) {
        String token = account.secret("token");
        if (token == null) {
            throw new GpsProviderException(Kind.AUTH, "The Wialon connection needs an API token.");
        }
        String base = policy.require(account.endpointUrl(), GpsProvider.WIALON);
        ObjectNode params = json.createObjectNode();
        params.put("token", token);
        JsonNode result;
        try {
            result = call(base, "token/login", params, null);
        } catch (InvalidSession | WialonError refused) {
            throw new GpsProviderException(Kind.AUTH, "Wialon refused the API token.");
        }
        String sid = text(result.path("eid"));
        if (sid == null) {
            throw new GpsProviderException(Kind.UNAVAILABLE, "Wialon answered token/login without a session.");
        }
        Session session = new Session(fingerprint, base, sid, clock.instant());
        sessions.put(account.connectionId(), session);
        return session;
    }

    private JsonNode call(String base, String service, ObjectNode params, String sid) {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("svc", service);
        form.put("params", params == null ? "{}" : json.writeValueAsString(params));
        if (sid != null) {
            form.put("sid", sid);
        }
        String body = http.postForm(base + "/wialon/ajax.html", form, VENDOR);
        JsonNode answer;
        try {
            answer = json.readTree(body);
        } catch (JacksonException malformed) {
            throw new GpsProviderException(Kind.UNAVAILABLE, "Wialon answered something that is not JSON.");
        }
        JsonNode error = answer.path("error");
        if (error.isNumber() && error.asInt() != 0) {
            int code = error.asInt();
            if (code == INVALID_SESSION) {
                throw new InvalidSession();
            }
            if (code == 1003) {
                throw new GpsProviderException(Kind.RATE_LIMITED, "Wialon allows one request at a time (error 1003).");
            }
            if ("token/login".equals(service) && (code == 4 || code == 7 || code == 8)) {
                throw new WialonError(code);
            }
            if (code == 7) {
                throw new GpsProviderException(Kind.AUTH, "Wialon denied access (error 7): the token lacks the "
                        + "rights to read units.");
            }
            throw new GpsProviderException(Kind.UNAVAILABLE, "Wialon error " + code + ".");
        }
        return answer;
    }

    private static String plate(JsonNode profileFields) {
        if (!profileFields.isObject()) {
            return null;
        }
        for (JsonNode field : profileFields) {
            if ("registration_plate".equals(text(field.path("n")))) {
                return text(field.path("v"));
            }
        }
        return null;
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

    private static String fingerprint(Account account) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(String.valueOf(account.endpointUrl()).getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            digest.update(String.valueOf(account.secret("token")).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    record Session(String fingerprint, String base, String sid, Instant lastUsed) {

        Session touched(Instant at) {
            return new Session(fingerprint, base, sid, at);
        }

        @Override
        public String toString() {
            return "Session[base=" + base + "]";
        }
    }

    private static final class InvalidSession extends RuntimeException {
        InvalidSession() {
            super("invalid session", null, false, false);
        }
    }

    private static final class WialonError extends RuntimeException {
        WialonError(int code) {
            super("Wialon error " + code, null, false, false);
        }
    }
}
