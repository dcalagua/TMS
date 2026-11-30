package com.ebim.tms.integration.connector;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A local, in-memory Odoo that speaks just enough JSON-RPC for the order connector (ADR-038):
 * {@code common.authenticate} and {@code object.execute_kw} for {@code stock.picking}
 * ({@code search_read}, {@code search_count}, {@code message_post}), {@code res.partner.read},
 * {@code stock.move.search_read} and {@code product.product.read}. Nothing leaves the machine.
 */
public final class StubOdooServer implements AutoCloseable {

    public static final String DATABASE = "odoo_demo";
    public static final String USER = "tms@demo.example";
    public static final String API_KEY = "odoo-api-key-0123456789";
    public static final int UID = 7;

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    private final HttpServer server;
    public final List<ObjectNode> pickings = new CopyOnWriteArrayList<>();
    public final Map<Integer, ObjectNode> partners = new LinkedHashMap<>();
    public final List<ObjectNode> moves = new CopyOnWriteArrayList<>();
    public final Map<Integer, ObjectNode> products = new LinkedHashMap<>();
    /** {@code "<picking id>|<html body>"} for every message_post received. */
    public final List<String> notes = new CopyOnWriteArrayList<>();
    public final AtomicInteger calls = new AtomicInteger();

    public StubOdooServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/jsonrpc", this::handle);
        server.start();
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    /** Loads the fixture document ({@code picking, partner, moves, products}) as Odoo's rows. */
    public void load(JsonNode document) {
        pickings.add((ObjectNode) document.get("picking").deepCopy());
        ObjectNode partner = (ObjectNode) document.get("partner");
        partners.put(partner.get("id").asInt(), partner.deepCopy());
        for (JsonNode move : document.get("moves")) {
            moves.add((ObjectNode) move.deepCopy());
        }
        for (JsonNode product : document.get("products")) {
            products.put(product.get("id").asInt(), (ObjectNode) product.deepCopy());
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        calls.incrementAndGet();
        JsonNode request = JSON.readTree(exchange.getRequestBody().readAllBytes());
        JsonNode params = request.get("params");
        String service = params.get("service").asString();
        String method = params.get("method").asString();
        JsonNode args = params.get("args");
        ObjectNode response = JSON.createObjectNode();
        response.put("jsonrpc", "2.0");
        response.set("id", request.get("id"));
        try {
            if ("common".equals(service) && "authenticate".equals(method)) {
                boolean ok = DATABASE.equals(args.get(0).asString()) && USER.equals(args.get(1).asString())
                        && API_KEY.equals(args.get(2).asString());
                if (ok) {
                    response.put("result", UID);
                } else {
                    response.put("result", false);
                }
            } else if ("object".equals(service) && "execute_kw".equals(method)) {
                if (!API_KEY.equals(args.get(2).asString())) {
                    throw new IllegalStateException("Access Denied");
                }
                response.set("result", execute(args.get(3).asString(), args.get(4).asString(), args.get(5),
                        args.get(6)));
            } else {
                throw new IllegalStateException("unsupported " + service + "." + method);
            }
        } catch (RuntimeException failure) {
            ObjectNode error = response.putObject("error");
            error.put("code", 200);
            error.put("message", "Odoo Server Error");
            error.putObject("data").put("message", failure.getMessage());
        }
        byte[] bytes = JSON.writeValueAsBytes(response);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private JsonNode execute(String model, String method, JsonNode args, JsonNode kwargs) {
        return switch (model + "." + method) {
            case "stock.picking.search_read" -> array(filterPickings(args.get(0), kwargs));
            case "stock.picking.search_count" -> JSON.getNodeFactory().numberNode(filterPickings(args.get(0), null).size());
            case "stock.picking.message_post" -> {
                notes.add(args.get(0).get(0).asInt() + "|" + kwargs.get("body").asString());
                yield JSON.getNodeFactory().numberNode(99);
            }
            case "res.partner.read" -> array(byIds(partners, args.get(0)));
            case "product.product.read" -> array(byIds(products, args.get(0)));
            case "stock.move.search_read" -> {
                Set<Integer> pickingIds = new HashSet<>();
                for (JsonNode id : args.get(0).get(0).get(2)) {
                    pickingIds.add(id.asInt());
                }
                yield array(moves.stream().filter(move -> pickingIds.contains(move.get("picking_id").get(0).asInt()))
                        .map(move -> (JsonNode) move).toList());
            }
            default -> throw new IllegalStateException("unsupported " + model + "." + method);
        };
    }

    private List<JsonNode> filterPickings(JsonNode domain, JsonNode kwargs) {
        List<ObjectNode> matching = new ArrayList<>(pickings);
        for (JsonNode clause : domain) {
            String field = clause.get(0).asString();
            String operator = clause.get(1).asString();
            JsonNode value = clause.get(2);
            matching.removeIf(picking -> !matches(picking, field, operator, value));
        }
        matching.sort(Comparator.comparing((ObjectNode picking) -> picking.get("write_date").asString())
                .thenComparing(picking -> picking.get("id").asInt()));
        int limit = kwargs != null && kwargs.get("limit") != null ? kwargs.get("limit").asInt() : Integer.MAX_VALUE;
        return matching.stream().limit(limit).map(picking -> (JsonNode) picking).toList();
    }

    private static boolean matches(ObjectNode picking, String field, String operator, JsonNode value) {
        if ("picking_type_code".equals(field)) {
            return true; // every stub picking is an outgoing delivery
        }
        String actual = picking.get(field) == null ? null : picking.get(field).asString();
        return switch (operator) {
            case "in" -> {
                for (JsonNode option : value) {
                    if (option.asString().equals(actual)) {
                        yield true;
                    }
                }
                yield false;
            }
            case ">=" -> actual != null && actual.compareTo(value.asString()) >= 0;
            case "=" -> value.asString().equals(actual);
            default -> throw new IllegalStateException("unsupported operator " + operator);
        };
    }

    private static List<JsonNode> byIds(Map<Integer, ObjectNode> rows, JsonNode ids) {
        List<JsonNode> found = new ArrayList<>();
        for (JsonNode id : ids) {
            ObjectNode row = rows.get(id.asInt());
            if (row != null) {
                found.add(row);
            }
        }
        return found;
    }

    private static ArrayNode array(List<JsonNode> rows) {
        ArrayNode array = JSON.createArrayNode();
        rows.forEach(array::add);
        return array;
    }

    /** Raises the picking's write_date and changes its state, as Odoo does when it is edited. */
    public void touch(int pickingId, String state, String writeDate) {
        for (ObjectNode picking : pickings) {
            if (picking.get("id").asInt() == pickingId) {
                picking.put("state", state);
                picking.put("write_date", writeDate);
            }
        }
    }

    static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
