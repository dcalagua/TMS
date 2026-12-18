package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.notification.application.CustomerNotificationProperties;
import com.ebim.tms.notification.application.port.CustomerMessagingPort;
import com.ebim.tms.notification.domain.MessageChannel;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Meta's WhatsApp Business Cloud API (ADR-032 decision 2):
 * {@code POST {apiUrl}/{phoneNumberId}/messages} with a bearer token.
 *
 * <p>With a {@code templateKey} the message is a <b>template message</b> - the only kind WhatsApp lets a
 * business start outside the customer's 24-hour service window - whose body parameters are the policy's
 * placeholders in order of appearance ({@code {{1}}} is the first one used). Without it, the rendered text
 * goes as a plain text message, which Meta accepts only inside that window; a refusal is recorded as a
 * permanent failure with Meta's own error text.
 *
 * <p>WhatsApp only: an SMS policy is reported as not supported, and the dispatcher skips it.
 */
public class WhatsAppCloudMessagingAdapter implements CustomerMessagingPort {

    private final CustomerNotificationProperties.WhatsAppCloud config;
    private final Duration timeout;
    private final ObjectMapper json;
    private final HttpClient http;

    public WhatsAppCloudMessagingAdapter(CustomerNotificationProperties properties, ObjectMapper json) {
        this.config = properties.whatsapp();
        this.timeout = properties.requestTimeout();
        this.json = json;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public String provider() {
        return CustomerNotificationProperties.WHATSAPP_CLOUD;
    }

    @Override
    public boolean isReady() {
        return config.configured();
    }

    @Override
    public boolean supports(MessageChannel channel) {
        return channel == MessageChannel.WHATSAPP;
    }

    @Override
    public SendResult send(OutboundMessage message) {
        if (!config.configured()) {
            return SendResult.permanent("WhatsApp Cloud is not configured: set WHATSAPP_CLOUD_TOKEN and "
                    + "WHATSAPP_CLOUD_PHONE_NUMBER_ID.");
        }
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(config.apiUrl() + "/" + config.phoneNumberId() + "/messages"))
                .timeout(timeout)
                .header("Authorization", "Bearer " + config.accessToken())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body(message, config.languageCode()))))
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException unreachable) {
            return SendResult.retryable("WhatsApp Cloud could not be reached: " + unreachable.getClass().getSimpleName());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return SendResult.retryable("Interrupted while sending through WhatsApp Cloud.");
        }
        SendResult.Outcome outcome = SendResult.outcomeOf(response.statusCode());
        if (outcome == SendResult.Outcome.SENT) {
            return SendResult.sent(messageId(response.body()));
        }
        String error = "WhatsApp Cloud answered HTTP " + response.statusCode() + ": " + abbreviate(response.body());
        return new SendResult(outcome, null, error);
    }

    /** The request body - package-private so a test can assert it without a server. */
    static Map<String, Object> body(OutboundMessage message, String languageCode) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("messaging_product", "whatsapp");
        body.put("recipient_type", "individual");
        // Meta wants the number without the plus.
        body.put("to", message.to().startsWith("+") ? message.to().substring(1) : message.to());
        if (message.templateKey() != null && !message.templateKey().isBlank()) {
            List<Map<String, Object>> parameters = new ArrayList<>();
            for (String value : message.templateParameters()) {
                parameters.add(Map.of("type", "text", "text", value == null || value.isBlank() ? "-" : value));
            }
            Map<String, Object> template = new LinkedHashMap<>();
            template.put("name", message.templateKey());
            template.put("language", Map.of("code", languageCode));
            List<Map<String, Object>> components = new ArrayList<>();
            if (!parameters.isEmpty()) {
                components.add(Map.of("type", "body", "parameters", parameters));
            }
            // The template pack's tracking button (V86): a URL button whose dynamic suffix is the token,
            // appended by Meta to the base URL the template was approved with (<public-base-url>/t/{{1}}).
            if (message.buttonUrlParameter() != null && !message.buttonUrlParameter().isBlank()) {
                components.add(Map.of("type", "button", "sub_type", "url", "index", "0",
                        "parameters", List.of(Map.of("type", "text", "text", message.buttonUrlParameter()))));
            }
            if (!components.isEmpty()) {
                template.put("components", components);
            }
            body.put("type", "template");
            body.put("template", template);
        } else {
            body.put("type", "text");
            body.put("text", Map.of("preview_url", true, "body", message.text()));
        }
        return body;
    }

    private String messageId(String responseBody) {
        try {
            JsonNode node = json.readTree(responseBody);
            JsonNode id = node.path("messages").path(0).path("id");
            return id.isMissingNode() || id.isNull() ? null : id.asString();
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
