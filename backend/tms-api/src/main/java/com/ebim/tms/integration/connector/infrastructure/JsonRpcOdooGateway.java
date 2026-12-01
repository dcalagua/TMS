package com.ebim.tms.integration.connector.infrastructure;

import com.ebim.tms.integration.application.WebhookTargetPolicy;
import com.ebim.tms.integration.connector.application.OdooGateway;
import com.ebim.tms.shared.io.BoundedHttp;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * {@link OdooGateway} over Odoo's JSON-RPC endpoint ({@code POST <base>/jsonrpc}).
 *
 * <ul>
 *   <li><b>SSRF.</b> The base URL is typed by a person, so it is held to the outbound webhook rule
 *       ({@link WebhookTargetPolicy}): https, a public address, no credentials in the URL - re-checked on
 *       every call, so a host re-pointed at an internal address after it was saved is refused.</li>
 *   <li><b>No redirects.</b> A redirect would re-send the API key to wherever it points.</li>
 *   <li><b>Bounded.</b> A connect and a request timeout; a slow Odoo delays its own connector's poll and
 *       nothing else.</li>
 *   <li><b>The key never leaves this class in a message.</b> Errors quote Odoo's own message, which never
 *       contains it.</li>
 * </ul>
 */
@Component
public class JsonRpcOdooGateway implements OdooGateway {

    private static final int MAX_ERROR_LENGTH = 300;

    /** The largest Odoo answer read; a search_read page is far smaller. */
    static final long MAX_RESPONSE_BYTES = 16L * 1024 * 1024;

    private final HttpClient http;
    private final ObjectMapper json;
    private final WebhookTargetPolicy targetPolicy;
    private final Duration requestTimeout;
    private final AtomicLong ids = new AtomicLong();

    public JsonRpcOdooGateway(ObjectMapper json, WebhookTargetPolicy targetPolicy,
            @Value("${tms.connectors.odoo.request-timeout:20s}") Duration requestTimeout) {
        this.json = json;
        this.targetPolicy = targetPolicy;
        this.requestTimeout = requestTimeout;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public Session authenticate(String baseUrl, String database, String username, String apiKey) {
        JsonNode result = call(baseUrl, "common", "authenticate", List.of(database, username, apiKey, Map.of()));
        if (result == null || !result.isNumber() || result.asInt() <= 0) {
            throw new OdooException("Odoo rechazó el usuario o la clave API para la base '" + database + "'.");
        }
        return new Session(baseUrl, database, result.asInt(), apiKey);
    }

    @Override
    public List<JsonNode> searchRead(Session session, String model, List<Object> domain, List<String> fields,
            String order, Integer limit) {
        Map<String, Object> kwargs = new LinkedHashMap<>();
        kwargs.put("fields", fields);
        if (order != null) {
            kwargs.put("order", order);
        }
        if (limit != null) {
            kwargs.put("limit", limit);
        }
        return list(execute(session, model, "search_read", List.of(domain), kwargs));
    }

    @Override
    public List<JsonNode> read(Session session, String model, List<Integer> ids, List<String> fields) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return list(execute(session, model, "read", List.of(ids), Map.of("fields", fields)));
    }

    @Override
    public int searchCount(Session session, String model, List<Object> domain) {
        JsonNode result = execute(session, model, "search_count", List.of(domain), Map.of());
        return result != null && result.isNumber() ? result.asInt() : 0;
    }

    @Override
    public void postNote(Session session, String model, int id, String htmlBody) {
        execute(session, model, "message_post", List.of(List.of(id)),
                OdooGateway.kwargs("body", htmlBody, "message_type", "comment", "subtype_xmlid", "mail.mt_note"));
    }

    private JsonNode execute(Session session, String model, String method, List<Object> args, Map<String, Object> kwargs) {
        List<Object> callArgs = new ArrayList<>();
        callArgs.add(session.database());
        callArgs.add(session.uid());
        callArgs.add(session.apiKey());
        callArgs.add(model);
        callArgs.add(method);
        callArgs.add(args);
        callArgs.add(kwargs);
        return call(session.baseUrl(), "object", "execute_kw", callArgs);
    }

    private JsonNode call(String baseUrl, String service, String method, List<Object> args) {
        String refusal = targetPolicy.rejectionReasonAtSendTime(baseUrl);
        if (refusal != null) {
            throw new OdooException("La URL de Odoo no está permitida: " + refusal.replace("targetUrl", "la URL"));
        }
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("service", service);
        params.put("method", method);
        params.put("args", args);
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("jsonrpc", "2.0");
        envelope.put("method", "call");
        envelope.put("params", params);
        envelope.put("id", ids.incrementAndGet());

        HttpResponse<String> response;
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(stripSlash(baseUrl) + "/jsonrpc"))
                    .timeout(requestTimeout)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("User-Agent", "TMS-by-EBIM/1.0 order-connector")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(envelope)))
                    .build();
            // Bounded in size and in total time, body included (review NS-08): the Odoo URL is the tenant's choice.
            response = BoundedHttp.sendForString(http, request, MAX_RESPONSE_BYTES, requestTimeout.multipliedBy(2));
        } catch (IOException unreachable) {
            throw new OdooException("No se pudo conectar con Odoo: " + clip(unreachable.getMessage()), unreachable);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new OdooException("La llamada a Odoo fue interrumpida.", interrupted);
        } catch (IllegalArgumentException badUrl) {
            throw new OdooException("La URL de Odoo no es válida.", badUrl);
        }
        if (response.statusCode() != 200) {
            throw new OdooException("Odoo respondió HTTP " + response.statusCode() + ".");
        }
        JsonNode body;
        try {
            body = json.readTree(response.body());
        } catch (JacksonException notJson) {
            throw new OdooException("Odoo no respondió JSON-RPC (¿es la URL de la instancia?).", notJson);
        }
        JsonNode error = body.get("error");
        if (error != null && !error.isNull()) {
            JsonNode data = error.get("data");
            String message = data != null && data.get("message") != null ? data.get("message").asString()
                    : error.get("message") != null ? error.get("message").asString() : "error";
            throw new OdooException("Odoo respondió un error: " + clip(message));
        }
        return body.get("result");
    }

    private static List<JsonNode> list(JsonNode result) {
        List<JsonNode> rows = new ArrayList<>();
        if (result != null && result.isArray()) {
            for (JsonNode row : result) {
                rows.add(row);
            }
        }
        return rows;
    }

    private static String stripSlash(String url) {
        String trimmed = url.strip();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static String clip(String message) {
        if (message == null) {
            return "sin detalle";
        }
        return message.length() <= MAX_ERROR_LENGTH ? message : message.substring(0, MAX_ERROR_LENGTH) + "…";
    }
}
