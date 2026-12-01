package com.ebim.tms.integration.connector;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A local Tiendanube REST API (V92): {@code GET /v1/{store_id}/orders/{id}} and {@code GET /v1/{store_id}/webhooks},
 * answering only to {@code Authentication: bearer <token>} of the store, and recording the {@code User-Agent}.
 * It can be switched to answer 500, as an API having a bad moment does. Nothing leaves the machine.
 */
public final class StubTiendanubeServer implements AutoCloseable {

    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private static final Pattern ORDER = Pattern.compile("^/v1/(\\d+)/orders/(\\d+)$");
    private static final Pattern WEBHOOKS = Pattern.compile("^/v1/(\\d+)/webhooks$");

    private final HttpServer server;
    /** store id -> access token. */
    public final Map<String, String> tokens = new ConcurrentHashMap<>();
    /** "store|order" -> the order. */
    public final Map<String, ObjectNode> orders = new ConcurrentHashMap<>();
    /** store id -> registered webhooks. */
    public final Map<String, ArrayNode> webhooks = new ConcurrentHashMap<>();
    public final List<String> requests = new CopyOnWriteArrayList<>();
    public final List<String> userAgents = new CopyOnWriteArrayList<>();
    public final AtomicBoolean failing = new AtomicBoolean();

    public StubTiendanubeServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/", this::handle);
        server.start();
    }

    /** What {@code tms.connectors.tiendanube.api-base-url} points at. */
    public String apiBaseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    public void put(String storeId, ObjectNode order) {
        orders.put(storeId + "|" + order.get("id").asString(), order);
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        requests.add(exchange.getRequestMethod() + " " + path);
        userAgents.add(String.valueOf(exchange.getRequestHeaders().getFirst("User-Agent")));
        if (failing.get()) {
            respond(exchange, 500, "{\"code\":500,\"message\":\"Internal Server Error\"}");
            return;
        }
        Matcher order = ORDER.matcher(path);
        Matcher hooks = WEBHOOKS.matcher(path);
        String store = order.matches() ? order.group(1) : hooks.matches() ? hooks.group(1) : null;
        if (store == null) {
            respond(exchange, 404, "{\"code\":404,\"message\":\"Not Found\"}");
            return;
        }
        String presented = exchange.getRequestHeaders().getFirst("Authentication");
        if (presented == null || !presented.equals("bearer " + tokens.get(store))) {
            respond(exchange, 401, "{\"code\":401,\"message\":\"Unauthorized\",\"description\":\"Invalid access token\"}");
            return;
        }
        if (order.matches()) {
            ObjectNode found = orders.get(store + "|" + order.group(2));
            if (found == null) {
                respond(exchange, 404, "{\"code\":404,\"message\":\"Not Found\",\"description\":\"Order with such id does not exist\"}");
            } else {
                respond(exchange, 200, JSON.writeValueAsString(found));
            }
        } else {
            respond(exchange, 200, JSON.writeValueAsString(webhooks.getOrDefault(store, JSON.createArrayNode())));
        }
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
