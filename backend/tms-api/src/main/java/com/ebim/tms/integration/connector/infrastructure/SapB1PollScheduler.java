package com.ebim.tms.integration.connector.infrastructure;

import com.ebim.tms.integration.connector.application.SapB1PollService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The timer behind {@link SapB1PollService} (ADR-038 addendum, V92). Off by default
 * ({@code tms.connectors.sapb1.polling.enabled=false}), like Odoo's: a deployment that turns it on is deciding
 * that TMS calls its customers' SAP Business One servers on a schedule. With it off, «Sincronizar ahora» still
 * works. How often each connector is actually polled is its {@code next_poll_at}, set by the poll interval.
 */
@Component
public class SapB1PollScheduler {

    private static final Logger log = LoggerFactory.getLogger(SapB1PollScheduler.class);

    private final SapB1PollService polls;
    private final boolean enabled;

    public SapB1PollScheduler(SapB1PollService polls,
            @Value("${tms.connectors.sapb1.polling.enabled:false}") boolean enabled) {
        this.polls = polls;
        this.enabled = enabled;
    }

    @Scheduled(fixedDelayString = "${tms.connectors.sapb1.tick:30s}", initialDelayString = "${tms.connectors.sapb1.tick:30s}")
    public void tick() {
        if (!enabled) {
            return;
        }
        try {
            int polled = polls.pollDue();
            if (polled > 0) {
                log.debug("SAP B1 connectors polled: {}", polled);
            }
        } catch (RuntimeException failure) {
            log.error("A SAP B1 poll pass failed; the next tick retries", failure);
        }
    }
}
