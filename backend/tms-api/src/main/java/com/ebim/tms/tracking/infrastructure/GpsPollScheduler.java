package com.ebim.tms.tracking.infrastructure;

import com.ebim.tms.tracking.application.GpsPollingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The timer behind the GPS poller (V85). Registered only when {@code tms.gps.polling.enabled=true} -
 * {@code havingValue="true"} rather than mere presence, for the reason {@code WebhookDispatchScheduler}
 * records - and {@code GpsPollingService.pollDue} checks the flag again, so the service is safe to call
 * from a test or a console.
 *
 * <p>{@code fixedDelay}: a slow pass (a vendor timing out) runs less often instead of overlapping itself.
 * Each connection has its own interval; this tick only decides how often TMS looks for due ones.
 */
@Component
@ConditionalOnProperty(prefix = "tms.gps.polling", name = "enabled", havingValue = "true")
public class GpsPollScheduler {

    private static final Logger log = LoggerFactory.getLogger(GpsPollScheduler.class);

    private final GpsPollingService pollingService;

    public GpsPollScheduler(GpsPollingService pollingService) {
        this.pollingService = pollingService;
    }

    @Scheduled(fixedDelayString = "${tms.gps.polling.tick:15s}", initialDelayString = "${tms.gps.polling.tick:15s}")
    public void pollDue() {
        try {
            pollingService.pollDue();
        } catch (RuntimeException failure) {
            log.error("A GPS polling pass failed; the next pass retries", failure);
        }
    }
}
