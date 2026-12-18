package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.notification.application.CustomerNotificationProperties;
import com.ebim.tms.notification.application.port.CustomerMessagingPort;
import com.ebim.tms.shared.reference.TemplateEmailPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ObjectMapper;

/**
 * Picks the one {@link CustomerMessagingPort} from {@code tms.customer-notifications.provider} (ADR-032
 * decision 2). An unknown name falls back to {@code LOG} with a warning rather than failing the boot: a
 * typo in a provider name must not take the product down, and it must not send either.
 */
@Configuration
@EnableConfigurationProperties(CustomerNotificationProperties.class)
public class CustomerMessagingConfig {

    private static final Logger log = LoggerFactory.getLogger(CustomerMessagingConfig.class);

    @Bean
    CustomerMessagingPort customerMessagingPort(CustomerNotificationProperties properties, ObjectMapper json,
            TemplateEmailPort templateEmail) {
        return new ChannelRoutingMessagingPort(phonePort(properties, json), emailPort(properties, templateEmail));
    }

    /**
     * The EMAIL channel (V86, ADR-032 addendum): {@code MAILHUB} sends through EBIM MailHub; {@code LOG}, the
     * default, records the message as sent and lets nothing leave - email is opted into apart from the
     * phone provider, since a deployment's MailHub token is there for password resets already.
     */
    static CustomerMessagingPort emailPort(CustomerNotificationProperties properties, TemplateEmailPort templateEmail) {
        return switch (properties.emailProvider()) {
            case CustomerNotificationProperties.MAILHUB -> {
                MailHubCustomerEmailAdapter adapter = new MailHubCustomerEmailAdapter(templateEmail);
                if (!adapter.isReady()) {
                    log.warn("Customer notification email provider MAILHUB is not configured; email notices will fail until it is.");
                }
                yield adapter;
            }
            case CustomerNotificationProperties.LOG -> new LogMessagingAdapter();
            default -> {
                log.warn("Unknown customer notification email provider '{}'; using LOG (nothing is sent).",
                        properties.emailProvider());
                yield new LogMessagingAdapter();
            }
        };
    }

    private static CustomerMessagingPort phonePort(CustomerNotificationProperties properties, ObjectMapper json) {
        CustomerMessagingPort port = switch (properties.provider()) {
            case CustomerNotificationProperties.WHATSAPP_CLOUD -> new WhatsAppCloudMessagingAdapter(properties, json);
            case CustomerNotificationProperties.TWILIO -> new TwilioMessagingAdapter(properties, json);
            case CustomerNotificationProperties.LOG -> new LogMessagingAdapter();
            default -> {
                log.warn("Unknown customer notification provider '{}'; using LOG (nothing is sent).",
                        properties.provider());
                yield new LogMessagingAdapter();
            }
        };
        if (!port.isReady()) {
            log.warn("Customer notification provider {} is not configured; messages will fail until it is.",
                    port.provider());
        }
        return port;
    }
}
