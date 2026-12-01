package com.ebim.tms.tracking.infrastructure;

import com.ebim.tms.shared.io.BoundedHttp;
import com.ebim.tms.tracking.domain.GpsProviderException;
import com.ebim.tms.tracking.domain.GpsProviderException.Kind;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The one HTTP client of the GPS adapters (V85): a timeout on every call, redirects never followed (a
 * 3xx to an internal host would walk around {@link GpsEndpointPolicy}), and the transport failures a
 * poller has to tell apart turned into {@link GpsProviderException} kinds. Never logs a body - a
 * vendor request carries a credential and a vendor answer carries a fleet.
 */
final class GpsHttp {

    /** The largest vendor answer read: thousands of devices are well under it. */
    static final long MAX_RESPONSE_BYTES = 16L * 1024 * 1024;

    private final HttpClient client;
    private final Duration timeout;

    GpsHttp(Duration timeout) {
        this.timeout = timeout;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    String postJson(String url, String body, String vendor) {
        return send(HttpRequest.newBuilder(URI.create(url))
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build(), vendor);
    }

    String postForm(String url, Map<String, String> form, String vendor) {
        String body = form.entrySet().stream()
                .map(entry -> URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        return send(HttpRequest.newBuilder(URI.create(url))
                .timeout(timeout)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build(), vendor);
    }

    private String send(HttpRequest request, String vendor) {
        HttpResponse<String> response;
        try {
            // Bounded in size and in total time, body included (review NS-08): a Wialon host is the tenant's choice.
            response = BoundedHttp.sendForString(client, request, MAX_RESPONSE_BYTES, timeout.multipliedBy(2));
        } catch (IOException unreachable) {
            throw new GpsProviderException(Kind.UNAVAILABLE, vendor + " could not be reached ("
                    + unreachable.getClass().getSimpleName() + ").", null, unreachable);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new GpsProviderException(Kind.UNAVAILABLE, "Interrupted while calling " + vendor + ".");
        }
        int status = response.statusCode();
        if (status == 429) {
            throw new GpsProviderException(Kind.RATE_LIMITED, vendor + " answered 429 Too Many Requests.",
                    retryAfter(response), null);
        }
        if (status == 401 || status == 403) {
            throw new GpsProviderException(Kind.AUTH, vendor + " refused the credential (HTTP " + status + ").");
        }
        if (status < 200 || status >= 300) {
            throw new GpsProviderException(Kind.UNAVAILABLE, vendor + " answered HTTP " + status + ".");
        }
        return response.body();
    }

    private static Duration retryAfter(HttpResponse<String> response) {
        return response.headers().firstValue("Retry-After").map(value -> {
            try {
                long seconds = Long.parseLong(value.trim());
                return seconds > 0 ? Duration.ofSeconds(Math.min(seconds, 3600)) : null;
            } catch (NumberFormatException httpDate) {
                return null;
            }
        }).orElse(null);
    }
}
