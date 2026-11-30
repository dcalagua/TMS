package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.notification.application.DriverPushDispatchService;
import com.ebim.tms.notification.application.PushProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The timer behind the driver push worker (V89, ADR-039). {@code fixedDelay}, so a slow provider makes
 * the passes rarer instead of overlapping. {@code tms.push.dispatch-enabled=false} stops it (the test
 * profile does, and drives the dispatcher by hand).
 */
@Component
public class DriverPushDispatchScheduler {

    private static final Logger log = LoggerFactory.getLogger(DriverPushDispatchScheduler.class);

    private final DriverPushDispatchService dispatchService;
    private final PushProperties properties;

    public DriverPushDispatchScheduler(DriverPushDispatchService dispatchService, PushProperties properties) {
        this.dispatchService = dispatchService;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${tms.push.poll-interval:5s}", initialDelayString = "${tms.push.poll-interval:5s}")
    public void dispatchDue() {
        if (!properties.dispatchEnabled()) {
            return;
        }
        try {
            dispatchService.dispatchDue();
        } catch (RuntimeException failure) {
            log.error("A driver push pass failed; the next pass retries the same pushes", failure);
        }
    }
}
