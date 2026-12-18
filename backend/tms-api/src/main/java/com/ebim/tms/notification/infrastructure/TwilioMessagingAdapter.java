package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.notification.application.CustomerNotificationProperties;
import com.ebim.tms.notification.application.port.CustomerMessagingPort;
import com.ebim.tms.notification.domain.MessageChannel;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Twilio Programmable Messaging (ADR-032 decision 2), SMS and WhatsApp:
 * {@code POST {apiUrl}/Accounts/{sid}/Messages.json}, form-encoded, HTTP Basic with the account SID and
 * auth token. WhatsApp numbers are prefixed {@code whatsapp:} on both ends. Twilio sends the rendered
 * text; its WhatsApp templates are matched by Twilio from the text itself, so {@code templateKey} is not
 * used here.
 */
public class TwilioMessagingAdapter implements CustomerMessagingPort {

    private final CustomerNotificationProperties.Twilio config;
    private final Duration timeout;
    private final ObjectMapper json;
    private final HttpClient http;

    public TwilioMessagingAdapter(CustomerNotificationProperties properties, ObjectMapper json) {
        this.config = properties.twilio();
        this.timeout = properties.requestTimeout();
        this.json = json;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public String provider() {
        return CustomerNotificationProperties.TWILIO;
    }

    @Override
    public boolean isReady() {
        return config.configured();
    }

    @Override
    public boolean supports(MessageChannel channel) {
        return switch (channel) {
            case SMS -> !config.smsFrom().isEmpty() || !config.messagingServiceSid().isEmpty();
            case WHATSAPP -> !config.whatsappFrom().isEmpty() || !config.messagingServiceSid().isEmpty();
            // Email goes through MailHub (V86), never through Twilio.
            case EMAIL -> false;
        };
    }

    @Override
    public SendResult send(OutboundMessage message) {
        if (!config.configured()) {
            return SendResult.permanent("Twilio is not configured: set TWILIO_ACCOUNT_SID, TWILIO_AUTH_TOKEN and a "
                    + "sender.");
        }
        String credentials = Base64.getEncoder()
                .encodeToString((config.accountSid() + ":" + config.authToken()).getBytes(StandardCharsets.UTF_8));
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(config.apiUrl() + "/Accounts/" + config.accountSid() + "/Messages.json"))
                .timeout(timeout)
                .header("Authorization", "Basic " + credentials)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(formOf(form(message, config))))
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException unreachable) {
            return SendResult.retryable("Twilio could not be reached: " + unreachable.getClass().getSimpleName());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return SendResult.retryable("Interrupted while sending through Twilio.");
        }
        SendResult.Outcome outcome = SendResult.outcomeOf(response.statusCode());
        if (outcome == SendResult.Outcome.SENT) {
            return SendResult.sent(sid(response.body()));
        }
        String error = "Twilio answered HTTP " + response.statusCode() + ": " + abbreviate(response.body());
        return new SendResult(outcome, null, error);
    }

    /** The form fields - package-private so a test can assert them without a server. */
    static Map<String, String> form(OutboundMessage message, CustomerNotificationProperties.Twilio config) {
        boolean whatsapp = message.channel() == MessageChannel.WHATSAPP;
        Map<String, String> form = new LinkedHashMap<>();
        form.put("To", whatsapp ? "whatsapp:" + message.to() : message.to());
        if (!config.messagingServiceSid().isEmpty()) {
            form.put("MessagingServiceSid", config.messagingServiceSid());
        } else {
            form.put("From", whatsapp ? "whatsapp:" + config.whatsappFrom() : config.smsFrom());
        }
        form.put("Body", message.text());
        return form;
    }

    private static String formOf(Map<String, String> fields) {
        return fields.entrySet().stream()
                .map(entry -> URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }

    private String sid(String responseBody) {
        try {
            JsonNode node = json.readTree(responseBody);
            JsonNode sid = node.path("sid");
            return sid.isMissingNode() || sid.isNull() ? null : sid.asString();
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    private static String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= 300 ? text : text.substring(0, 300) + "...";
    }
}
