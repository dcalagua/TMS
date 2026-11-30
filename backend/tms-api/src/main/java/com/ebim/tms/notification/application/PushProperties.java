package com.ebim.tms.notification.application;

import java.time.Duration;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code tms.push.*} (V89, ADR-039): push notifications to drivers' phones. Credentials come from the
 * environment and are never logged: {@link Fcm#toString()} redacts them.
 *
 * @param provider {@code LOG} (default: records the push as sent, nothing leaves the system) or {@code FCM}
 * @param dispatchEnabled whether the worker runs at all (tests drive it by hand)
 * @param maxAttempts attempts per push before it is FAILED (1..10)
 */
@ConfigurationProperties(prefix = "tms.push")
public record PushProperties(
        String provider,
        Boolean dispatchEnabled,
        Integer batchSize,
        Integer maxAttempts,
        Duration retryBaseDelay,
        Duration retryMaxDelay,
        Duration requestTimeout,
        Duration suspendedBackoff,
        Integer maxDevicesPerPush,
        Fcm fcm) {

    public static final String LOG = "LOG";
    public static final String FCM = "FCM";

    public PushProperties {
        provider = provider == null || provider.isBlank() ? LOG : provider.trim().toUpperCase(Locale.ROOT);
        dispatchEnabled = dispatchEnabled == null || dispatchEnabled;
        batchSize = batchSize == null || batchSize < 1 ? 50 : Math.min(batchSize, 500);
        maxAttempts = maxAttempts == null || maxAttempts < 1 ? 5 : Math.min(maxAttempts, 10);
        retryBaseDelay = positive(retryBaseDelay, Duration.ofSeconds(30));
        retryMaxDelay = positive(retryMaxDelay, Duration.ofMinutes(15));
        requestTimeout = positive(requestTimeout, Duration.ofSeconds(10));
        suspendedBackoff = positive(suspendedBackoff, Duration.ofMinutes(15));
        maxDevicesPerPush = maxDevicesPerPush == null || maxDevicesPerPush < 1 ? 50 : Math.min(maxDevicesPerPush, 500);
        fcm = fcm == null ? new Fcm(null, null, null, null, null, null, null) : fcm;
    }

    private static Duration positive(Duration value, Duration fallback) {
        return value == null || value.isNegative() || value.isZero() ? fallback : value;
    }

    /**
     * Firebase Cloud Messaging, HTTP v1 API, authenticated as a Google service account (OAuth 2.0 JWT
     * bearer grant, scope {@code firebase.messaging}). Either the whole service-account JSON
     * ({@code TMS_PUSH_FCM_SERVICE_ACCOUNT_JSON}) or its three parts.
     *
     * @param projectId the Firebase project id ({@code TMS_PUSH_FCM_PROJECT_ID}); taken from the JSON when absent
     * @param serviceAccountJson the service-account key file's contents - a secret
     * @param clientEmail the service account's e-mail, when the JSON is not given
     * @param privateKey the service account's PKCS#8 PEM private key, when the JSON is not given - a secret
     * @param tokenUri {@code https://oauth2.googleapis.com/token} by default
     * @param apiUrl {@code https://fcm.googleapis.com} by default
     * @param androidChannelId the Android notification channel the app creates, {@code tms_driver} by default
     */
    public record Fcm(String projectId, String serviceAccountJson, String clientEmail, String privateKey,
            String tokenUri, String apiUrl, String androidChannelId) {

        public static final String DEFAULT_TOKEN_URI = "https://oauth2.googleapis.com/token";
        public static final String DEFAULT_API_URL = "https://fcm.googleapis.com";

        public Fcm {
            projectId = trim(projectId);
            serviceAccountJson = trim(serviceAccountJson);
            clientEmail = trim(clientEmail);
            privateKey = privateKey == null ? "" : privateKey;
            tokenUri = trim(tokenUri);
            apiUrl = apiUrl == null || apiUrl.isBlank() ? DEFAULT_API_URL : apiUrl.trim().replaceAll("/+$", "");
            androidChannelId = androidChannelId == null || androidChannelId.isBlank() ? "tms_driver"
                    : androidChannelId.trim();
        }

        private static String trim(String value) {
            return value == null ? "" : value.trim();
        }

        public boolean configured() {
            return !serviceAccountJson.isEmpty()
                    || (!projectId.isEmpty() && !clientEmail.isEmpty() && !privateKey.isBlank());
        }

        @Override
        public String toString() {
            return "Fcm[projectId=" + projectId + ", serviceAccountJson="
                    + (serviceAccountJson.isEmpty() ? "<empty>" : "<set>") + ", clientEmail=" + clientEmail
                    + ", privateKey=" + (privateKey.isBlank() ? "<empty>" : "<set>") + ", tokenUri=" + tokenUri
                    + ", apiUrl=" + apiUrl + ", androidChannelId=" + androidChannelId + "]";
        }
    }
}
