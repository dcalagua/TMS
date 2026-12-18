package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.notification.application.PushProperties;
import com.ebim.tms.notification.application.port.PushNotificationPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@code tms.push.provider=LOG} (default, V88): every push is recorded as sent and nothing leaves the
 * system - the whole flow, outbox to history, works in a demo with no Firebase project. Logs the type and
 * the trip, never the token.
 */
public class LogPushAdapter implements PushNotificationPort {

    private static final Logger log = LoggerFactory.getLogger(LogPushAdapter.class);

    @Override
    public String provider() {
        return PushProperties.LOG;
    }

    @Override
    public boolean isReady() {
        return true;
    }

    @Override
    public PushResult send(String registrationToken, PushMessage message) {
        log.info("Push (LOG provider, not sent): type={} trip={}", message.data().get("type"),
                message.data().get("tripId"));
        return PushResult.sent(null);
    }
}
