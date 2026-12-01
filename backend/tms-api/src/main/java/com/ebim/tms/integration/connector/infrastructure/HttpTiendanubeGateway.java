package com.ebim.tms.integration.connector.infrastructure;

import com.ebim.tms.integration.connector.application.TiendanubeGateway;
import com.ebim.tms.shared.io.BoundedHttp;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * {@link TiendanubeGateway} over the Tiendanube REST API (V92).
 *
 * <ul>
 *   <li><b>Fixed host.</b> The API base is the deployment's ({@code tms.connectors.tiendanube.api-base-url},
 *       default {@code https://api.tiendanube.com/v1}; Nuvemshop's {@code https://api.nuvemshop.com.br/v1} is
 *       the same API). A tenant chooses only the store id and the order id, both checked to be digits before
 *       they enter the path, so no tenant input can point TMS at another server.</li>
 *   <li><b>No redirects</b>: a redirect would re-send the access token to wherever it points.</li>
 *   <li><b>Bounded</b> in size and time (review NS-08) - a webhook waits on this call, and Tiendanube gives
 *       up on a webhook after a few seconds.</li>
 *   <li><b>The token never leaves this class in a message.</b></li>
 * </ul>
 */
@Component
public class HttpTiendanubeGateway implements TiendanubeGateway {

    /** The largest answer read; one order is a few kilobytes. */
    static final long MAX_RESPONSE_BYTES = 2L * 1024 * 1024;

    private static final Pattern DIGITS = Pattern.compile("^[0-9]{1,20}$");

    private final HttpClient http;
    private final ObjectMapper json;
    private final String apiBaseUrl;
    private final String userAgent;
    private final Duration timeout;

    public HttpTiendanubeGateway(ObjectMapper json,
            @Value("${tms.connectors.tiendanube.api-base-url:https://api.tiendanube.com/v1}") String apiBaseUrl,
            @Value("${tms.connectors.tiendanube.user-agent:TMS by EBIM order-connector}") String userAgent,
            @Value("${tms.connectors.tiendanube.request-timeout:8s}") Duration timeout) {
        this.json = json;
        this.apiBaseUrl = apiBaseUrl.strip().replaceAll("/+$", "");
        this.userAgent = userAgent;
        this.timeout = timeout;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public Optional<JsonNode> order(String storeId, String orderId, String accessToken) {
        HttpResponse<String> response = get("/" + digits(storeId) + "/orders/" + digits(orderId), accessToken);
        if (response.statusCode() == 404) {
            return Optional.empty();
        }
        requireOk(response);
        JsonNode body = parse(response.body());
        if (!body.isObject() || body.get("id") == null) {
            throw new TiendanubeException("Tiendanube no devolvió un pedido.");
        }
        return Optional.of(body);
    }

    @Override
    public List<JsonNode> webhooks(String storeId, String accessToken) {
        HttpResponse<String> response = get("/" + digits(storeId) + "/webhooks", accessToken);
        requireOk(response);
        List<JsonNode> rows = new ArrayList<>();
        JsonNode body = parse(response.body());
        if (body.isArray()) {
            body.forEach(rows::add);
        }
        return rows;
    }

    private HttpResponse<String> get(String path, String accessToken) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(apiBaseUrl + path))
                    .timeout(timeout)
                    .header("Authentication", "bearer " + accessToken)
                    .header("Accept", "application/json")
                    .header("User-Agent", userAgent)
                    .GET()
                    .build();
            return BoundedHttp.sendForString(http, request, MAX_RESPONSE_BYTES, timeout.plusSeconds(2));
        } catch (IOException unreachable) {
            throw new TiendanubeException("No se pudo conectar con Tiendanube.", unreachable);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new TiendanubeException("La llamada a Tiendanube fue interrumpida.", interrupted);
        }
    }

    private static void requireOk(HttpResponse<String> response) {
        int status = response.statusCode();
        if (status == 401 || status == 403) {
            throw new TiendanubeException("Tiendanube rechazó el token de acceso (HTTP " + status
                    + "): revisa el token y que la app tenga el permiso read_orders.");
        }
        if (status == 429) {
            throw new TiendanubeException("Tiendanube limitó las llamadas (HTTP 429); se reintentará.");
        }
        if (status != 200) {
            throw new TiendanubeException("Tiendanube respondió HTTP " + status + ".");
        }
    }

    private JsonNode parse(String body) {
        try {
            return json.readTree(body);
        } catch (JacksonException notJson) {
            throw new TiendanubeException("Tiendanube no respondió JSON.", notJson);
        }
    }

    private static String digits(String value) {
        if (value == null || !DIGITS.matcher(value.strip()).matches()) {
            throw new TiendanubeException("Identificador de Tiendanube no válido.");
        }
        return value.strip();
    }
}
