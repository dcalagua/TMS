package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.notification.application.PushProperties;
import com.ebim.tms.notification.application.port.PushNotificationPort;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ObjectMapper;

/**
 * Picks the one {@link PushNotificationPort} from {@code tms.push.provider} (V88, ADR-039). An unknown
 * name falls back to {@code LOG} with a warning, the rule of {@code CustomerMessagingConfig}: a typo must
 * not take the product down, and it must not send either. An {@code FCM} provider without usable
 * credentials boots and fails each push readably, so the history says why nothing rang.
 */
@Configuration
@EnableConfigurationProperties(PushProperties.class)
public class PushConfig {

    private static final Logger log = LoggerFactory.getLogger(PushConfig.class);

    @Bean
    PushNotificationPort pushNotificationPort(PushProperties properties, ObjectMapper json, Clock clock) {
        PushNotificationPort port = switch (properties.provider()) {
            case PushProperties.FCM -> new FcmPushAdapter(properties, json, clock, HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build());
            case PushProperties.LOG -> new LogPushAdapter();
            default -> {
                log.warn("Unknown push provider '{}'; using LOG (nothing is sent).", properties.provider());
                yield new LogPushAdapter();
            }
        };
        if (!port.isReady()) {
            log.warn("Push provider {} is not configured; pushes will fail until it is.", port.provider());
        } else {
            log.info("Driver push notifications: provider {}", port.provider());
        }
        return port;
    }
}
