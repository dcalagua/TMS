package com.ebim.tms.notification.application;

import java.time.Duration;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code tms.customer-notifications.*} (V80, ADR-032). Credentials come from the environment and are
 * never logged: {@link #toString()} redacts them.
 *
 * @param provider {@code LOG} (default), {@code WHATSAPP_CLOUD} or {@code TWILIO}
 * @param publicBaseUrl the frontend's public origin; a message links to {@code <publicBaseUrl>/t/<token>}
 * @param dispatchEnabled whether the worker runs at all (tests drive it by hand)
 * @param maxAttempts attempts per message before it is FAILED (1..10)
 * @param emailProvider how the EMAIL channel (V86, ADR-032 addendum) leaves: {@code LOG} (default - recorded
 *     as sent, nothing leaves) or {@code MAILHUB} (EBIM MailHub, ADR-031, through {@code TemplateEmailPort})
 */
@ConfigurationProperties(prefix = "tms.customer-notifications")
public record CustomerNotificationProperties(
        String provider,
        String publicBaseUrl,
        Boolean dispatchEnabled,
        Integer batchSize,
        Integer maxAttempts,
        Duration retryBaseDelay,
        Duration retryMaxDelay,
        Duration requestTimeout,
        Duration suspendedBackoff,
        WhatsAppCloud whatsapp,
        Twilio twilio,
        String emailProvider) {

    public static final String LOG = "LOG";
    public static final String WHATSAPP_CLOUD = "WHATSAPP_CLOUD";
    public static final String TWILIO = "TWILIO";
    public static final String MAILHUB = "MAILHUB";

    public CustomerNotificationProperties {
        provider = provider == null || provider.isBlank() ? LOG : provider.trim().toUpperCase(Locale.ROOT);
        publicBaseUrl = publicBaseUrl == null || publicBaseUrl.isBlank() ? "http://localhost:5173"
                : publicBaseUrl.trim().replaceAll("/+$", "");
        dispatchEnabled = dispatchEnabled == null || dispatchEnabled;
        batchSize = batchSize == null || batchSize < 1 ? 50 : Math.min(batchSize, 500);
        maxAttempts = maxAttempts == null || maxAttempts < 1 ? 5 : Math.min(maxAttempts, 10);
        retryBaseDelay = positive(retryBaseDelay, Duration.ofMinutes(1));
        retryMaxDelay = positive(retryMaxDelay, Duration.ofMinutes(30));
        requestTimeout = positive(requestTimeout, Duration.ofSeconds(15));
        suspendedBackoff = positive(suspendedBackoff, Duration.ofMinutes(15));
        whatsapp = whatsapp == null ? new WhatsAppCloud(null, null, null, null) : whatsapp;
        twilio = twilio == null ? new Twilio(null, null, null, null, null, null) : twilio;
        emailProvider = emailProvider == null || emailProvider.isBlank() ? LOG
                : emailProvider.trim().toUpperCase(Locale.ROOT);
    }

    private static Duration positive(Duration value, Duration fallback) {
        return value == null || value.isNegative() || value.isZero() ? fallback : value;
    }

    /**
     * Meta WhatsApp Business Cloud API.
     *
     * @param apiUrl {@code https://graph.facebook.com/v21.0} by default
     * @param accessToken a system-user token ({@code WHATSAPP_CLOUD_TOKEN})
     * @param phoneNumberId the sender's phone number id ({@code WHATSAPP_CLOUD_PHONE_NUMBER_ID})
     * @param languageCode the language of the approved templates, {@code es} by default
     */
    public record WhatsAppCloud(String apiUrl, String accessToken, String phoneNumberId, String languageCode) {

        public WhatsAppCloud {
            apiUrl = apiUrl == null || apiUrl.isBlank() ? "https://graph.facebook.com/v21.0"
                    : apiUrl.trim().replaceAll("/+$", "");
            accessToken = accessToken == null ? "" : accessToken.trim();
            phoneNumberId = phoneNumberId == null ? "" : phoneNumberId.trim();
            languageCode = languageCode == null || languageCode.isBlank() ? "es" : languageCode.trim();
        }

        public boolean configured() {
            return !accessToken.isEmpty() && !phoneNumberId.isEmpty();
        }

        @Override
        public String toString() {
            return "WhatsAppCloud[apiUrl=" + apiUrl + ", accessToken=" + (accessToken.isEmpty() ? "<empty>" : "<set>")
                    + ", phoneNumberId=" + phoneNumberId + ", languageCode=" + languageCode + "]";
        }
    }

    /**
     * Twilio Programmable Messaging.
     *
     * @param smsFrom the SMS sender ({@code +1...}); or {@code messagingServiceSid} instead
     * @param whatsappFrom the WhatsApp sender, {@code +1...} (sent as {@code whatsapp:+1...})
     */
    public record Twilio(String apiUrl, String accountSid, String authToken, String smsFrom, String whatsappFrom,
            String messagingServiceSid) {

        public Twilio {
            apiUrl = apiUrl == null || apiUrl.isBlank() ? "https://api.twilio.com/2010-04-01"
                    : apiUrl.trim().replaceAll("/+$", "");
            accountSid = accountSid == null ? "" : accountSid.trim();
            authToken = authToken == null ? "" : authToken.trim();
            smsFrom = smsFrom == null ? "" : smsFrom.trim();
            whatsappFrom = whatsappFrom == null ? "" : whatsappFrom.trim();
            messagingServiceSid = messagingServiceSid == null ? "" : messagingServiceSid.trim();
        }

        public boolean configured() {
            return !accountSid.isEmpty() && !authToken.isEmpty()
                    && (!smsFrom.isEmpty() || !whatsappFrom.isEmpty() || !messagingServiceSid.isEmpty());
        }

        @Override
        public String toString() {
            return "Twilio[apiUrl=" + apiUrl + ", accountSid=" + accountSid + ", authToken="
                    + (authToken.isEmpty() ? "<empty>" : "<set>") + ", smsFrom=" + smsFrom + ", whatsappFrom="
                    + whatsappFrom + ", messagingServiceSid=" + messagingServiceSid + "]";
        }
    }
}
