package com.ebim.tms.notification.application;

import com.ebim.tms.notification.domain.MessageChannel;
import java.util.List;

/**
 * Sends one message to one final customer (V80, ADR-032 decision 2). Three implementations, one chosen by
 * {@code tms.customer-notifications.provider}: {@code LOG} (default - records the message as sent and lets
 * nothing leave the system, so a demo works with no provider), {@code WHATSAPP_CLOUD} (Meta's WhatsApp
 * Business Cloud API) and {@code TWILIO} (SMS and WhatsApp).
 *
 * <p>Called by the dispatcher with no transaction open, so a slow provider holds no lock. Never throws
 * for a provider answer: every outcome is a {@link SendResult}. The message carries the tracking link in
 * clear - it is the only place the token exists - so an implementation logs neither {@link OutboundMessage#text()}
 * nor its parameters.
 */
public interface CustomerMessagingPort {

    /** The provider's name as it is recorded on the row ({@code LOG}, {@code WHATSAPP_CLOUD}, {@code TWILIO}). */
    String provider();

    /** Whether the provider is configured well enough to try at all. */
    boolean isReady();

    /** Whether this provider can carry the channel. */
    boolean supports(MessageChannel channel);

    SendResult send(OutboundMessage message);

    /**
     * @param to E.164 phone, {@code +51987654321}
     * @param text the whole rendered text, link included
     * @param templateKey the provider's approved template name, or null to send {@code text} as free text
     * @param templateParameters the template's body parameters, in order ({@code {{1}}}, {@code {{2}}}...)
     * @param idempotencyKey stable across retries of one message - the row id
     */
    record OutboundMessage(MessageChannel channel, String to, String text, String templateKey,
            List<String> templateParameters, String idempotencyKey) {

        public OutboundMessage {
            templateParameters = templateParameters == null ? List.of() : List.copyOf(templateParameters);
        }

        @Override
        public String toString() {
            // Never the text, never the parameters: they hold the tracking link token.
            return "OutboundMessage[channel=" + channel + ", templateKey=" + templateKey + ", key=" + idempotencyKey
                    + "]";
        }
    }

    /**
     * @param outcome {@code SENT}, {@code RETRYABLE} (timeouts, 429, 5xx) or {@code PERMANENT} (4xx: a bad
     *     number, a missing template - waiting will not fix it)
     */
    record SendResult(Outcome outcome, String providerMessageId, String error) {

        public enum Outcome {
            SENT,
            RETRYABLE,
            PERMANENT
        }

        public static SendResult sent(String providerMessageId) {
            return new SendResult(Outcome.SENT, providerMessageId, null);
        }

        public static SendResult retryable(String error) {
            return new SendResult(Outcome.RETRYABLE, null, error);
        }

        public static SendResult permanent(String error) {
            return new SendResult(Outcome.PERMANENT, null, error);
        }

        /** The usual reading of an HTTP status: 2xx sent, 408/429/5xx worth another try, the rest final. */
        public static Outcome outcomeOf(int status) {
            if (status >= 200 && status < 300) {
                return Outcome.SENT;
            }
            if (status == 408 || status == 429 || status >= 500) {
                return Outcome.RETRYABLE;
            }
            return Outcome.PERMANENT;
        }
    }
}
