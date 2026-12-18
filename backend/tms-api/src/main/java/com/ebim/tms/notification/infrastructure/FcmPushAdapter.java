package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.notification.application.PushProperties;
import com.ebim.tms.notification.application.port.PushNotificationPort;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Firebase Cloud Messaging, HTTP v1 API (V88, ADR-039):
 * {@code POST {apiUrl}/v1/projects/{projectId}/messages:send} with an OAuth 2.0 access token.
 *
 * <p><b>The token.</b> Google's service-account flow, by hand and with the JDK only: a JWT
 * ({@code RS256}, {@code iss} = the service account, {@code scope} = {@code firebase.messaging},
 * {@code aud} = the token endpoint, one hour) signed with the account's private key and exchanged at
 * {@code tokenUri} with {@code grant_type=urn:ietf:params:oauth:grant-type:jwt-bearer}. The access token
 * is cached until a minute before it expires, and dropped and fetched again once if FCM answers 401.
 *
 * <p><b>The answer.</b> 2xx is sent. {@code UNREGISTERED} (404), {@code SENDER_ID_MISMATCH} (403) and an
 * {@code INVALID_ARGUMENT} about the registration token mean the phone will never receive anything on
 * that token: {@link PushResult.Outcome#INVALID_TOKEN}, and the dispatcher revokes the device. 429 and
 * 5xx are worth another try; any other refusal is final.
 *
 * <p>The registration token, the private key and the access token appear in no log line and no stored
 * error: an error text is FCM's own message, with the token cut out if FCM echoed it.
 */
public class FcmPushAdapter implements PushNotificationPort {

    static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";
    static final String JWT_BEARER = "urn:ietf:params:oauth:grant-type:jwt-bearer";
    private static final Duration TOKEN_LIFETIME = Duration.ofHours(1);
    private static final Duration TOKEN_MARGIN = Duration.ofMinutes(1);

    private final PushProperties.Fcm config;
    private final Duration timeout;
    private final ObjectMapper json;
    private final Clock clock;
    private final HttpClient http;
    private final Credentials credentials;

    private String accessToken;
    private Instant accessTokenExpiresAt = Instant.EPOCH;

    /** The service account, resolved once. Null when nothing usable is configured. */
    record Credentials(String projectId, String clientEmail, PrivateKey privateKey, String tokenUri) {

        @Override
        public String toString() {
            return "Credentials[projectId=" + projectId + ", clientEmail=" + clientEmail + "]";
        }
    }

    public FcmPushAdapter(PushProperties properties, ObjectMapper json, Clock clock, HttpClient http) {
        this.config = properties.fcm();
        this.timeout = properties.requestTimeout();
        this.json = json;
        this.clock = clock;
        this.http = http;
        this.credentials = resolve(config, json);
    }

    @Override
    public String provider() {
        return PushProperties.FCM;
    }

    @Override
    public boolean isReady() {
        return credentials != null;
    }

    @Override
    public PushResult send(String registrationToken, PushMessage message) {
        if (credentials == null) {
            return PushResult.permanent("FCM is not configured: set TMS_PUSH_FCM_SERVICE_ACCOUNT_JSON (or the "
                    + "project id, client e-mail and private key).");
        }
        Attempt first = sendOnce(registrationToken, message, false);
        if (first.unauthorized()) {
            // 401: the cached access token was revoked or expired early. Once more, with a fresh one.
            return sendOnce(registrationToken, message, true).result();
        }
        return first.result();
    }

    /** One call to FCM; {@code unauthorized} when it answered 401 (the result is then RETRYABLE). */
    private record Attempt(PushResult result, boolean unauthorized) {

        static Attempt of(PushResult result) {
            return new Attempt(result, false);
        }
    }

    private Attempt sendOnce(String registrationToken, PushMessage message, boolean refreshToken) {
        String bearer;
        try {
            bearer = accessToken(refreshToken);
        } catch (TokenFailure failure) {
            return Attempt.of(failure.permanent ? PushResult.permanent(failure.getMessage())
                    : PushResult.retryable(failure.getMessage()));
        }
        URI uri = URI.create(config.apiUrl() + "/v1/projects/" + credentials.projectId() + "/messages:send");
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .header("Authorization", "Bearer " + bearer)
                .header("Content-Type", "application/json; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body(registrationToken, message,
                        config.androidChannelId()))))
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException unreachable) {
            return Attempt.of(PushResult.retryable("FCM could not be reached: "
                    + unreachable.getClass().getSimpleName()));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Attempt.of(PushResult.retryable("Interrupted while sending through FCM."));
        }
        int status = response.statusCode();
        if (status >= 200 && status < 300) {
            return Attempt.of(PushResult.sent(text(response.body(), "name")));
        }
        String error = "FCM answered HTTP " + status + ": " + redact(errorText(response.body()), registrationToken);
        if (status == 401) {
            forgetAccessToken();
            return new Attempt(PushResult.retryable(error), true);
        }
        return Attempt.of(classify(status, response.body(), error));
    }

    private synchronized void forgetAccessToken() {
        accessToken = null;
        accessTokenExpiresAt = Instant.EPOCH;
    }

    private PushResult classify(int status, String responseBody, String error) {
        String errorCode = fcmErrorCode(responseBody);
        if ("UNREGISTERED".equals(errorCode) || "SENDER_ID_MISMATCH".equals(errorCode) || status == 404
                || (status == 400 && "INVALID_ARGUMENT".equals(errorCode)
                        && error.toLowerCase(java.util.Locale.ROOT).contains("registration token"))) {
            return PushResult.invalidToken(error);
        }
        if (status == 408 || status == 429 || status >= 500) {
            return PushResult.retryable(error);
        }
        return PushResult.permanent(error);
    }

    /** The FCM v1 message - package-private so a test can assert it without a server. */
    static Map<String, Object> body(String registrationToken, PushMessage message, String androidChannelId) {
        Map<String, Object> android = new LinkedHashMap<>();
        android.put("priority", "HIGH");
        if (message.collapseKey() != null) {
            android.put("collapse_key", message.collapseKey());
        }
        android.put("notification", Map.of("channel_id", androidChannelId));
        Map<String, Object> inner = new LinkedHashMap<>();
        inner.put("token", registrationToken);
        inner.put("notification", Map.of("title", message.title(), "body", message.body()));
        inner.put("data", message.data());
        inner.put("android", android);
        return Map.of("message", inner);
    }

    // --- the OAuth 2.0 access token ---------------------------------------------------------------

    private static final class TokenFailure extends Exception {

        private final boolean permanent;

        TokenFailure(String message, boolean permanent) {
            super(message);
            this.permanent = permanent;
        }
    }

    private synchronized String accessToken(boolean refresh) throws TokenFailure {
        Instant now = clock.instant();
        if (!refresh && accessToken != null && now.isBefore(accessTokenExpiresAt.minus(TOKEN_MARGIN))) {
            return accessToken;
        }
        String assertion = signedAssertion(now);
        String form = "grant_type=" + URLEncoder.encode(JWT_BEARER, StandardCharsets.UTF_8) + "&assertion="
                + URLEncoder.encode(assertion, StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(URI.create(credentials.tokenUri()))
                .timeout(timeout)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException unreachable) {
            throw new TokenFailure("Google OAuth could not be reached: " + unreachable.getClass().getSimpleName(),
                    false);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new TokenFailure("Interrupted while asking Google OAuth for a token.", false);
        }
        int status = response.statusCode();
        if (status < 200 || status >= 300) {
            // 400/401 invalid_grant: a wrong key or a deleted account - no retry fixes that.
            boolean permanent = status >= 400 && status < 500 && status != 408 && status != 429;
            throw new TokenFailure("Google OAuth answered HTTP " + status + ": "
                    + abbreviate(text(response.body(), "error")), permanent);
        }
        String token = text(response.body(), "access_token");
        if (token == null || token.isBlank()) {
            throw new TokenFailure("Google OAuth answered without an access token.", false);
        }
        long expiresIn = 3600;
        try {
            JsonNode expires = json.readTree(response.body()).path("expires_in");
            if (expires.isNumber()) {
                expiresIn = expires.asLong();
            }
        } catch (RuntimeException ignored) {
            // The default hour.
        }
        accessToken = token;
        accessTokenExpiresAt = now.plusSeconds(expiresIn);
        return token;
    }

    /** The JWT bearer assertion: header.claims.signature, base64url without padding. */
    String signedAssertion(Instant now) throws TokenFailure {
        Base64.Encoder base64 = Base64.getUrlEncoder().withoutPadding();
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iss", credentials.clientEmail());
        claims.put("scope", SCOPE);
        claims.put("aud", credentials.tokenUri());
        claims.put("iat", now.getEpochSecond());
        claims.put("exp", now.plus(TOKEN_LIFETIME).getEpochSecond());
        String unsigned = base64.encodeToString("{\"alg\":\"RS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8))
                + "." + base64.encodeToString(json.writeValueAsString(claims).getBytes(StandardCharsets.UTF_8));
        try {
            Signature signer = Signature.getInstance("SHA256withRSA");
            signer.initSign(credentials.privateKey());
            signer.update(unsigned.getBytes(StandardCharsets.US_ASCII));
            return unsigned + "." + base64.encodeToString(signer.sign());
        } catch (GeneralSecurityException unusable) {
            throw new TokenFailure("The service account's private key could not sign: "
                    + unusable.getClass().getSimpleName(), true);
        }
    }

    // --- configuration ---------------------------------------------------------------------------

    /** The service account from the JSON, else from the three properties; null when neither is usable. */
    static Credentials resolve(PushProperties.Fcm config, ObjectMapper json) {
        String projectId = config.projectId();
        String clientEmail = config.clientEmail();
        String pem = config.privateKey();
        String tokenUri = config.tokenUri();
        if (!config.serviceAccountJson().isEmpty()) {
            try {
                JsonNode account = json.readTree(config.serviceAccountJson());
                projectId = projectId.isEmpty() ? account.path("project_id").asString("") : projectId;
                clientEmail = clientEmail.isEmpty() ? account.path("client_email").asString("") : clientEmail;
                pem = pem.isBlank() ? account.path("private_key").asString("") : pem;
                tokenUri = tokenUri.isEmpty() ? account.path("token_uri").asString("") : tokenUri;
            } catch (RuntimeException unreadable) {
                return null;
            }
        }
        if (projectId.isEmpty() || clientEmail.isEmpty() || pem.isBlank()) {
            return null;
        }
        PrivateKey key = privateKeyOf(pem);
        if (key == null) {
            return null;
        }
        return new Credentials(projectId, clientEmail, key,
                tokenUri.isEmpty() ? PushProperties.Fcm.DEFAULT_TOKEN_URI : tokenUri);
    }

    /** PKCS#8 PEM, as Google writes it; {@code \n} escapes from an environment variable are accepted. */
    static PrivateKey privateKeyOf(String pem) {
        String body = pem.replace("\\n", "\n")
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
        try {
            byte[] der = Base64.getDecoder().decode(body);
            return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (IllegalArgumentException | GeneralSecurityException unusable) {
            return null;
        }
    }

    // --- reading answers -------------------------------------------------------------------------

    private String text(String body, String field) {
        try {
            JsonNode value = json.readTree(body).path(field);
            return value.isMissingNode() || value.isNull() ? null : value.asString();
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    private String errorText(String body) {
        try {
            JsonNode error = json.readTree(body).path("error");
            String status = error.path("status").asString("");
            String message = error.path("message").asString("");
            return abbreviate((status + " " + message).trim());
        } catch (RuntimeException unreadable) {
            return abbreviate(body);
        }
    }

    /** {@code error.details[].errorCode} of the google.firebase.fcm.v1.FcmError detail, else {@code error.status}. */
    String fcmErrorCode(String body) {
        try {
            JsonNode error = json.readTree(body).path("error");
            for (JsonNode detail : error.path("details")) {
                JsonNode code = detail.path("errorCode");
                if (!code.isMissingNode() && !code.isNull()) {
                    return code.asString();
                }
            }
            JsonNode status = error.path("status");
            return status.isMissingNode() ? null : status.asString();
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    private static String redact(String text, String registrationToken) {
        return registrationToken == null || registrationToken.isEmpty() ? text
                : text.replace(registrationToken, "<token>");
    }

    private static String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= 300 ? text : text.substring(0, 300) + "...";
    }
}
