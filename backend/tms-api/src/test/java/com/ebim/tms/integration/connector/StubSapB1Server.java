package com.ebim.tms.integration.connector;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.SSLContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A local, in-memory SAP Business One Service Layer that speaks just enough of {@code /b1s/v1} for the order
 * connector (ADR-038 addendum, V92): {@code Login} (cookies {@code B1SESSION} and {@code ROUTEID}),
 * {@code Logout}, paged {@code GET Orders} with the connector's {@code $filter} on status and
 * {@code UpdateDate}/{@code UpdateTime}, {@code Orders/$count}, {@code BusinessPartners}, {@code GET} and
 * {@code PATCH Orders(n)}. A session can be expired on demand (Service Layer answers 401). Nothing leaves the
 * machine.
 */
public final class StubSapB1Server implements AutoCloseable {

    public static final String COMPANY_DB = "SBO_ANDINA";
    public static final String USER = "manager";
    public static final String PASSWORD = "b1-password-0123";

    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private static final Pattern CURSOR = Pattern.compile(
            "UpdateDate gt '([0-9-]+)' or \\(UpdateDate eq '[0-9-]+' and UpdateTime ge '([0-9:]+)'\\)");
    private static final Pattern CARD_CODE = Pattern.compile("CardCode eq '((?:[^']|'')*)'");
    private static final Pattern ENTITY = Pattern.compile("^/b1s/v1/Orders\\((\\d+)\\)$");

    private final HttpServer server;
    private final boolean https;
    public final List<ObjectNode> orders = new CopyOnWriteArrayList<>();
    public final Map<String, ObjectNode> partners = new ConcurrentHashMap<>();
    private final Set<String> sessions = ConcurrentHashMap.newKeySet();
    public final AtomicInteger logins = new AtomicInteger();
    public final AtomicInteger logouts = new AtomicInteger();
    public final AtomicInteger pageRequests = new AtomicInteger();
    /** {@code "<DocEntry>|<json body>"} for every PATCH received. */
    public final List<String> patches = new CopyOnWriteArrayList<>();
    /** Every Cookie header the server saw on an authenticated call. */
    public final List<String> cookies = new CopyOnWriteArrayList<>();

    public StubSapB1Server() throws IOException {
        this(null);
    }

    /** With an {@link SSLContext}, the stub serves https with that context's certificate. */
    public StubSapB1Server(SSLContext tls) throws IOException {
        if (tls == null) {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            https = false;
        } else {
            HttpsServer secure = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            secure.setHttpsConfigurator(new HttpsConfigurator(tls));
            server = secure;
            https = true;
        }
        server.createContext("/b1s/v1/", this::handle);
        server.start();
        partners.put("C20000", partner("C20000", "Distribuidora Andina S.A.C.", "01 3265500", "+51 987 111 222",
                "compras@andina.example"));
        partners.put("C20010", partner("C20010", "Minimarket O'Higgins E.I.R.L.", "01 4440000", null, null));
    }

    public String baseUrl() {
        return (https ? "https" : "http") + "://127.0.0.1:" + server.getAddress().getPort();
    }

    /** Loads the {@code value} of a Service Layer page fixture as the server's documents. */
    public void load(JsonNode page) {
        for (JsonNode order : page.get("value")) {
            orders.add((ObjectNode) order.deepCopy());
        }
    }

    /** Service Layer's idle timeout, now: every session is forgotten. */
    public void expireSessions() {
        sessions.clear();
    }

    /** As B1 does when a person cancels a sales order. */
    public void cancel(int docEntry, String updateTime) {
        for (ObjectNode order : orders) {
            if (order.get("DocEntry").asInt() == docEntry) {
                order.put("Cancelled", "tYES");
                order.put("DocumentStatus", "bost_Close");
                order.put("UpdateTime", updateTime);
            }
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String query = exchange.getRequestURI().getQuery();
        String method = exchange.getRequestMethod();
        try {
            if (path.equals("/b1s/v1/Login") && method.equals("POST")) {
                login(exchange);
                return;
            }
            if (!authenticated(exchange)) {
                respond(exchange, 401, error(301, "Invalid session or session already timeout."));
                return;
            }
            if (path.equals("/b1s/v1/Logout")) {
                logouts.incrementAndGet();
                respond(exchange, 204, null);
            } else if (path.equals("/b1s/v1/Orders/$count")) {
                respondText(exchange, String.valueOf(filtered(query).size()));
            } else if (path.equals("/b1s/v1/Orders")) {
                pageRequests.incrementAndGet();
                page(exchange, query);
            } else if (path.equals("/b1s/v1/BusinessPartners")) {
                ArrayNode value = JSON.createArrayNode();
                Matcher codes = CARD_CODE.matcher(query == null ? "" : query);
                while (codes.find()) {
                    ObjectNode partner = partners.get(codes.group(1).replace("''", "'"));
                    if (partner != null) {
                        value.add(partner);
                    }
                }
                ObjectNode body = JSON.createObjectNode();
                body.set("value", value);
                respond(exchange, 200, body);
            } else if (ENTITY.matcher(path).matches()) {
                int docEntry = Integer.parseInt(ENTITY.matcher(path).replaceAll("$1"));
                ObjectNode order = orders.stream().filter(o -> o.get("DocEntry").asInt() == docEntry).findFirst()
                        .orElse(null);
                if (order == null) {
                    respond(exchange, 404, error(-2028, "No matching records found (ODBC -2028)"));
                } else if (method.equals("PATCH")) {
                    JsonNode change = JSON.readTree(exchange.getRequestBody().readAllBytes());
                    patches.add(docEntry + "|" + JSON.writeValueAsString(change));
                    change.properties().forEach(field -> order.set(field.getKey(), field.getValue()));
                    respond(exchange, 204, null);
                } else {
                    ObjectNode selected = JSON.createObjectNode();
                    selected.set("Comments", order.get("Comments"));
                    respond(exchange, 200, selected);
                }
            } else {
                respond(exchange, 404, error(-1, "Unsupported " + method + " " + path));
            }
        } catch (RuntimeException failure) {
            respond(exchange, 500, error(-1, String.valueOf(failure.getMessage())));
        }
    }

    private void login(HttpExchange exchange) throws IOException {
        JsonNode credentials = JSON.readTree(exchange.getRequestBody().readAllBytes());
        boolean ok = COMPANY_DB.equals(credentials.path("CompanyDB").asString())
                && USER.equals(credentials.path("UserName").asString())
                && PASSWORD.equals(credentials.path("Password").asString());
        if (!ok) {
            respond(exchange, 401, error(-304, "Fail to get DB Credentials from SLD"));
            return;
        }
        logins.incrementAndGet();
        String session = UUID.randomUUID().toString();
        sessions.add(session);
        exchange.getResponseHeaders().add("Set-Cookie", "B1SESSION=" + session + "; HttpOnly; Secure; SameSite=None");
        exchange.getResponseHeaders().add("Set-Cookie", "ROUTEID=.node1; path=/b1s; Secure; SameSite=None");
        ObjectNode body = JSON.createObjectNode();
        body.put("odata.metadata", baseUrl() + "/b1s/v1/$metadata#B1Sessions/@Element");
        body.put("SessionId", session);
        body.put("Version", "1000280");
        body.put("SessionTimeout", 30);
        respond(exchange, 200, body);
    }

    private boolean authenticated(HttpExchange exchange) {
        String cookie = exchange.getRequestHeaders().getFirst("Cookie");
        if (cookie == null) {
            return false;
        }
        cookies.add(cookie);
        for (String part : cookie.split(";")) {
            String pair = part.strip();
            if (pair.startsWith("B1SESSION=") && sessions.contains(pair.substring("B1SESSION=".length()))) {
                return true;
            }
        }
        return false;
    }

    private void page(HttpExchange exchange, String query) throws IOException {
        List<ObjectNode> matching = filtered(query);
        int skip = intParam(query, "$skip", 0);
        String prefer = exchange.getRequestHeaders().getFirst("Prefer");
        int pageSize = prefer != null && prefer.startsWith("odata.maxpagesize=")
                ? Integer.parseInt(prefer.substring("odata.maxpagesize=".length())) : 20;
        ArrayNode value = JSON.createArrayNode();
        String select = stringParam(query, "$select");
        matching.stream().skip(skip).limit(pageSize).forEach(order -> {
            if (select == null) {
                value.add(order);
            } else {
                // $select projects, as Service Layer does.
                ObjectNode projected = value.addObject();
                for (String field : select.split(",")) {
                    if (order.has(field.strip())) {
                        projected.set(field.strip(), order.get(field.strip()));
                    }
                }
            }
        });
        ObjectNode body = JSON.createObjectNode();
        body.put("odata.metadata", baseUrl() + "/b1s/v1/$metadata#Orders");
        body.set("value", value);
        if (skip + pageSize < matching.size()) {
            // As Service Layer does: relative, and with the query NOT percent-encoded.
            String base = query.replaceAll("&\\$skip=\\d+", "");
            body.put("odata.nextLink", "Orders?" + base + "&$skip=" + (skip + pageSize));
        }
        respond(exchange, 200, body);
    }

    private List<ObjectNode> filtered(String query) {
        String filter = query == null ? "" : query;
        Matcher cursor = CURSOR.matcher(filter);
        String fromDate = null;
        String fromTime = null;
        if (cursor.find()) {
            fromDate = cursor.group(1);
            fromTime = cursor.group(2);
        }
        boolean onlyOpen = filter.contains("DocumentStatus eq 'bost_Open'") && !filter.contains("Cancelled eq 'tYES'");
        List<ObjectNode> matching = new ArrayList<>();
        for (ObjectNode order : orders) {
            boolean open = "bost_Open".equals(order.get("DocumentStatus").asString());
            boolean cancelled = "tYES".equals(order.get("Cancelled").asString());
            if (onlyOpen ? !open : !(open || cancelled)) {
                continue;
            }
            if (fromDate != null) {
                String date = order.get("UpdateDate").asString();
                String time = order.get("UpdateTime").asString();
                int byDate = date.compareTo(fromDate);
                if (byDate < 0 || (byDate == 0 && time.compareTo(fromTime) < 0)) {
                    continue;
                }
            }
            matching.add(order);
        }
        matching.sort(Comparator.comparing((ObjectNode o) -> o.get("UpdateDate").asString())
                .thenComparing(o -> o.get("UpdateTime").asString())
                .thenComparing(o -> o.get("DocEntry").asInt()));
        return matching;
    }

    private static String stringParam(String query, String name) {
        if (query == null) {
            return null;
        }
        for (String pair : query.split("&")) {
            if (pair.startsWith(name + "=")) {
                return pair.substring(name.length() + 1);
            }
        }
        return null;
    }

    private static int intParam(String query, String name, int fallback) {
        if (query == null) {
            return fallback;
        }
        for (String pair : query.split("&")) {
            if (pair.startsWith(name + "=")) {
                return Integer.parseInt(pair.substring(name.length() + 1));
            }
        }
        return fallback;
    }

    private static ObjectNode partner(String code, String name, String phone, String cellular, String email) {
        ObjectNode partner = JSON.createObjectNode();
        partner.put("CardCode", code);
        partner.put("CardName", name);
        partner.put("Phone1", phone);
        partner.put("Cellular", cellular);
        partner.put("EmailAddress", email);
        return partner;
    }

    private static ObjectNode error(int code, String message) {
        ObjectNode body = JSON.createObjectNode();
        ObjectNode error = body.putObject("error");
        error.put("code", code);
        ObjectNode text = error.putObject("message");
        text.put("lang", "en-us");
        text.put("value", message);
        return body;
    }

    private static void respond(HttpExchange exchange, int status, JsonNode body) throws IOException {
        if (body == null) {
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
            return;
        }
        byte[] bytes = JSON.writeValueAsBytes(body);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static void respondText(HttpExchange exchange, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "text/plain");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
