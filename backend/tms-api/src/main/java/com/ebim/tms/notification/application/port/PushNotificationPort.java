package com.ebim.tms.notification.application.port;

import java.util.Map;

/**
 * Delivers one notification to one phone (V88, ADR-039). Two implementations, one chosen by
 * {@code tms.push.provider}: {@code LOG} (default - records the push as sent and lets nothing leave the
 * system) and {@code FCM} (Firebase Cloud Messaging, HTTP v1). No vendor SDK: a JDK HTTP client.
 *
 * <p>Called by the dispatcher with no transaction open. Never throws for a provider answer: every
 * outcome is a {@link PushResult}. The registration token is a method argument and nothing else - it is
 * in no record's {@code toString}, no log line and no stored error text.
 */
public interface PushNotificationPort {

    /** The provider's name as recorded on the row ({@code LOG}, {@code FCM}). */
    String provider();

    /** Whether the provider is configured well enough to try at all. */
    boolean isReady();

    PushResult send(String registrationToken, PushMessage message);

    /**
     * @param data what the app reads to open the right screen: {@code type}, {@code tripId},
     *     {@code stopId} - strings, as FCM requires
     * @param collapseKey pushes with the same key replace each other on the phone (one per trip and type)
     */
    record PushMessage(String title, String body, Map<String, String> data, String collapseKey) {

        public PushMessage {
            data = data == null ? Map.of() : Map.copyOf(data);
        }
    }

    /**
     * @param outcome {@code SENT}; {@code RETRYABLE} (timeouts, 429, 5xx); {@code PERMANENT} (a refusal
     *     waiting will not fix); {@code INVALID_TOKEN} (the phone uninstalled the app or the token belongs
     *     to another project - the device is revoked)
     */
    record PushResult(Outcome outcome, String providerMessageId, String error) {

        public enum Outcome {
            SENT,
            RETRYABLE,
            PERMANENT,
            INVALID_TOKEN
        }

        public static PushResult sent(String providerMessageId) {
            return new PushResult(Outcome.SENT, providerMessageId, null);
        }

        public static PushResult retryable(String error) {
            return new PushResult(Outcome.RETRYABLE, null, error);
        }

        public static PushResult permanent(String error) {
            return new PushResult(Outcome.PERMANENT, null, error);
        }

        public static PushResult invalidToken(String error) {
            return new PushResult(Outcome.INVALID_TOKEN, null, error);
        }
    }
}
