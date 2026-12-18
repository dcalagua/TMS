package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.notification.application.CustomerNotificationProperties;
import com.ebim.tms.notification.application.port.CustomerMessagingPort;
import com.ebim.tms.notification.domain.MessageChannel;
import com.ebim.tms.shared.reference.TemplateEmailPort;
import com.ebim.tms.shared.reference.TemplateEmailPort.TemplateEmail;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The EMAIL channel of customer notifications over EBIM MailHub (V86, ADR-032 addendum), through the one
 * mail port of the product, {@link TemplateEmailPort} (ADR-031). MailHub holds the template - layout,
 * sender, subject - and TMS names it ({@code tms-aviso-*}) and passes the variables.
 *
 * <p>The row id is MailHub's idempotency key: a retry after a timeout whose email did leave is not a
 * second email. {@link TemplateEmailPort} reports a refusal as an exception whose message carries the HTTP
 * status; it is read back into the usual outcomes (408, 429 and 5xx worth another try, any other 4xx
 * final), and anything without a status - a network failure - is retryable.
 *
 * <p>Logs nothing of its own: the variables carry the tracking link.
 */
public class MailHubCustomerEmailAdapter implements CustomerMessagingPort {

    private static final Pattern HTTP_STATUS = Pattern.compile("HTTP (\\d{3})");

    private final TemplateEmailPort email;

    public MailHubCustomerEmailAdapter(TemplateEmailPort email) {
        this.email = email;
    }

    @Override
    public String provider() {
        return CustomerNotificationProperties.MAILHUB;
    }

    @Override
    public boolean isReady() {
        return email.isAvailable();
    }

    @Override
    public boolean supports(MessageChannel channel) {
        return channel == MessageChannel.EMAIL;
    }

    @Override
    public SendResult send(OutboundMessage message) {
        if (!email.isAvailable()) {
            return SendResult.permanent("MailHub is not configured: set MAILHUB_URL and MAILHUB_TOKEN.");
        }
        if (message.templateKey() == null || message.templateKey().isBlank()) {
            return SendResult.permanent("An email notice needs a MailHub template.");
        }
        try {
            email.send(new TemplateEmail(List.of(message.to()), message.templateKey(), message.variables(),
                    "customer-notification:" + message.idempotencyKey(), message.idempotencyKey()));
            // MailHub answers no message id the history could show; the row id is the reference on its side.
            return SendResult.sent("mailhub-" + message.idempotencyKey());
        } catch (IllegalStateException refused) {
            return outcomeOf(refused.getMessage());
        }
    }

    /** MailHub's refusal, as an outcome. Package-private for the test. */
    static SendResult outcomeOf(String error) {
        String text = error == null ? "MailHub refused the email." : abbreviate(error);
        Matcher status = HTTP_STATUS.matcher(text);
        if (status.find()) {
            return new SendResult(SendResult.outcomeOf(Integer.parseInt(status.group(1))), null, text);
        }
        return SendResult.retryable(text);
    }

    private static String abbreviate(String text) {
        return text.length() <= 400 ? text : text.substring(0, 400) + "...";
    }
}
