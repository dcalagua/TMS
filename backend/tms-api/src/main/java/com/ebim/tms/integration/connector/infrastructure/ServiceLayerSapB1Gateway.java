package com.ebim.tms.integration.connector.infrastructure;

import com.ebim.tms.integration.application.WebhookTargetPolicy;
import com.ebim.tms.integration.connector.application.SapB1Gateway;
import com.ebim.tms.shared.io.BoundedHttp;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.net.ssl.SSLHandshakeException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * {@link SapB1Gateway} over SAP Business One Service Layer ({@code <base>/b1s/v1/...}), V92.
 *
 * <ul>
 *   <li><b>SSRF.</b> The base URL is typed by a person, so it is held to the outbound rule
 *       ({@link WebhookTargetPolicy}) on every call: https, no credentials in the URL, a public address -
 *       unless the deployment set {@code tms.connectors.sapb1.allow-private-network}, which admits private
 *       networks (RFC 1918, reached over a VPN) and still never loopback or link-local (metadata).</li>
 *   <li><b>TLS.</b> Verified always. A connector may pin its server's certificate (SHA-256); then that
 *       certificate, and only it, is trusted for that connector ({@link PinnedCertificateTrustManager}).</li>
 *   <li><b>Session.</b> {@code Login} returns {@code B1SESSION} (and {@code ROUTEID} behind the load
 *       balancer) as cookies, sent back on every call; a 401 (expired session) logs in once more and repeats
 *       the call. {@code Logout} closes it.</li>
 *   <li><b>No redirects</b> (they would re-send the session), <b>bounded</b> size and time (review NS-08), and
 *       a {@code nextLink} is followed only as a path on the same Service Layer.</li>
 *   <li><b>The password and the session never appear in a message.</b></li>
 * </ul>
 */
@Component
public class ServiceLayerSapB1Gateway implements SapB1Gateway {

    static final String ROOT = "/b1s/v1/";
    static final long MAX_RESPONSE_BYTES = 16L * 1024 * 1024;
    private static final int MAX_ERROR_LENGTH = 300;

    private final ObjectMapper json;
    private final WebhookTargetPolicy targetPolicy;
    private final boolean allowPrivateNetwork;
    private final Duration requestTimeout;
    private final HttpClient defaultClient;
    private final Map<String, HttpClient> pinnedClients = new ConcurrentHashMap<>();

    public ServiceLayerSapB1Gateway(ObjectMapper json, WebhookTargetPolicy targetPolicy,
            @Value("${tms.connectors.sapb1.allow-private-network:false}") boolean allowPrivateNetwork,
            @Value("${tms.connectors.sapb1.request-timeout:30s}") Duration requestTimeout) {
        this.json = json;
        this.targetPolicy = targetPolicy;
        this.allowPrivateNetwork = allowPrivateNetwork;
        this.requestTimeout = requestTimeout;
        this.defaultClient = builder().build();
    }

    @Override
    public Session login(Endpoint endpoint, String password) {
        Session session = new Session(endpoint, password, null);
        session.renew(authenticate(endpoint, password));
        return session;
    }

    @Override
    public Page page(Session session, String pathAndQuery, int pageSize) {
        JsonNode body = parse(send(session, "GET", relative(pathAndQuery), null,
                Map.of("Prefer", "odata.maxpagesize=" + pageSize)));
        List<JsonNode> rows = new ArrayList<>();
        JsonNode value = body.get("value");
        if (value != null && value.isArray()) {
            value.forEach(rows::add);
        }
        JsonNode next = body.get("odata.nextLink");
        if (next == null) {
            next = body.get("@odata.nextLink");
        }
        return new Page(rows, next == null || next.isNull() || next.asString().isBlank() ? null : next.asString());
    }

    @Override
    public JsonNode get(Session session, String pathAndQuery) {
        return parse(send(session, "GET", relative(pathAndQuery), null, Map.of()));
    }

    @Override
    public int count(Session session, String pathAndQuery) {
        String body = send(session, "GET", relative(pathAndQuery), null, Map.of()).strip();
        try {
            return Integer.parseInt(body.replace("﻿", ""));
        } catch (NumberFormatException notACount) {
            throw new SapB1Exception("SAP B1 no devolvió un conteo.");
        }
    }

    @Override
    public void patch(Session session, String path, Map<String, Object> body) {
        send(session, "PATCH", relative(path), json.writeValueAsString(body), Map.of());
    }

    @Override
    public void logout(Session session) {
        if (session == null || session.cookie() == null) {
            return;
        }
        try {
            exchange(session.endpoint(), "POST", "Logout", "", session.cookie(), Map.of());
        } catch (RuntimeException ignored) {
            // The session expires on its own; a failed logout costs nothing.
        }
    }

    // --- transport ---------------------------------------------------------------------------------

    /** One call with the session; an expired session (401) is renewed once and the call repeated. */
    private String send(Session session, String method, String path, String body, Map<String, String> headers) {
        HttpResponse<String> response = exchange(session.endpoint(), method, path, body, session.cookie(), headers);
        if (response.statusCode() == 401) {
            session.renew(authenticate(session.endpoint(), session.password()));
            response = exchange(session.endpoint(), method, path, body, session.cookie(), headers);
        }
        if (response.statusCode() / 100 != 2) {
            throw new SapB1Exception("SAP B1 respondió HTTP " + response.statusCode() + errorOf(response.body()) + ".");
        }
        return response.body();
    }

    private String authenticate(Endpoint endpoint, String password) {
        Map<String, Object> credentials = new LinkedHashMap<>();
        credentials.put("CompanyDB", endpoint.companyDb());
        credentials.put("UserName", endpoint.username());
        credentials.put("Password", password);
        HttpResponse<String> response = exchange(endpoint, "POST", "Login", json.writeValueAsString(credentials), null,
                Map.of());
        if (response.statusCode() == 401 || response.statusCode() == 400) {
            throw new SapB1Exception("SAP B1 rechazó la base, el usuario o la contraseña" + errorOf(response.body()) + ".");
        }
        if (response.statusCode() != 200) {
            throw new SapB1Exception("SAP B1 respondió HTTP " + response.statusCode() + " al iniciar sesión.");
        }
        String session = null;
        String route = null;
        for (String cookie : response.headers().allValues("Set-Cookie")) {
            String pair = cookie.split(";", 2)[0].strip();
            if (pair.startsWith("B1SESSION=")) {
                session = pair;
            } else if (pair.startsWith("ROUTEID=")) {
                route = pair;
            }
        }
        if (session == null) {
            JsonNode id = parse(response.body()).get("SessionId");
            if (id == null || id.isNull()) {
                throw new SapB1Exception("SAP B1 no devolvió una sesión.");
            }
            session = "B1SESSION=" + id.asString();
        }
        return route == null ? session : session + "; " + route;
    }

    private HttpResponse<String> exchange(Endpoint endpoint, String method, String path, String body, String cookie,
            Map<String, String> headers) {
        String refusal = targetPolicy.rejectionReasonAtSendTime(endpoint.baseUrl(), allowPrivateNetwork);
        if (refusal != null) {
            throw new SapB1Exception("La URL de SAP B1 no está permitida: " + refusal.replace("targetUrl", "la URL"));
        }
        try {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(stripSlash(endpoint.baseUrl()) + ROOT
                            + encode(path)))
                    .timeout(requestTimeout)
                    .header("Accept", "application/json")
                    .header("User-Agent", "TMS-by-EBIM/1.0 order-connector");
            if (cookie != null) {
                request.header("Cookie", cookie);
            }
            headers.forEach(request::header);
            if (body == null) {
                request.method(method, HttpRequest.BodyPublishers.noBody());
            } else {
                request.header("Content-Type", "application/json")
                        .method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            }
            return BoundedHttp.sendForString(client(endpoint), request.build(), MAX_RESPONSE_BYTES,
                    requestTimeout.multipliedBy(2));
        } catch (SSLHandshakeException untrusted) {
            throw new SapB1Exception(endpoint.tlsSha256() == null
                    ? "El certificado de SAP B1 no es de confianza. Si es autofirmado, fija su huella SHA-256 en el conector."
                    : "El certificado de SAP B1 no coincide con la huella fijada en el conector.", untrusted);
        } catch (IOException unreachable) {
            throw new SapB1Exception("No se pudo conectar con SAP B1: " + clip(unreachable.getMessage())
                    + " (¿el servidor es alcanzable desde TMS? Revisa la VPN).", unreachable);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new SapB1Exception("La llamada a SAP B1 fue interrumpida.", interrupted);
        } catch (IllegalArgumentException badUrl) {
            throw new SapB1Exception("La URL de SAP B1 no es válida.", badUrl);
        }
    }

    private HttpClient client(Endpoint endpoint) {
        if (endpoint.tlsSha256() == null || endpoint.tlsSha256().isBlank()) {
            return defaultClient;
        }
        return pinnedClients.computeIfAbsent(endpoint.tlsSha256(),
                pin -> builder().sslContext(PinnedCertificateTrustManager.sslContext(pin)).build());
    }

    private static HttpClient.Builder builder() {
        return HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER);
    }

    /**
     * A {@code nextLink} is relative to the service root ({@code Orders?$skip=20}) or absolute; either way only
     * its path under {@code /b1s/v1/} is kept, so a link can never point TMS at another host.
     */
    static String relative(String pathAndQuery) {
        String value = pathAndQuery.strip();
        int root = value.indexOf("/b1s/v1/");
        if (root >= 0) {
            value = value.substring(root + ROOT.length());
        } else if (value.startsWith("http://") || value.startsWith("https://")) {
            throw new SapB1Exception("SAP B1 devolvió un enlace de página fuera del Service Layer.");
        }
        while (value.startsWith("/")) {
            value = value.substring(1);
        }
        return value;
    }

    /**
     * Percent-encodes what may not appear raw in a URI (spaces, quotes in OData literals stay legal) and leaves
     * what is already encoded. Service Layer's own {@code nextLink} comes back unencoded.
     */
    static String encode(String pathAndQuery) {
        StringBuilder out = new StringBuilder();
        for (byte b : pathAndQuery.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            boolean allowed = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || "-._~:/?@!$&'()*+,;=%".indexOf(c) >= 0;
            if (allowed) {
                out.append((char) c);
            } else {
                out.append('%').append(String.format("%02X", c));
            }
        }
        return out.toString();
    }

    private JsonNode parse(String body) {
        try {
            return json.readTree(body);
        } catch (JacksonException notJson) {
            throw new SapB1Exception("SAP B1 no respondió JSON (¿es la URL del Service Layer?).", notJson);
        }
    }

    /** Service Layer's error message: {@code {"error": {"code": .., "message": {"value": ".."}}}} (v1) or a string (v2). */
    private String errorOf(String body) {
        try {
            JsonNode error = json.readTree(body).get("error");
            if (error == null) {
                return "";
            }
            JsonNode message = error.get("message");
            String text = message == null ? null : message.isObject() && message.get("value") != null
                    ? message.get("value").asString() : message.asString();
            return text == null || text.isBlank() ? "" : ": " + clip(text);
        } catch (RuntimeException notJson) {
            return "";
        }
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
