package com.ebim.tms.integration.connector.infrastructure;

import com.ebim.tms.integration.connector.application.OdooPollService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The timer behind {@link OdooPollService} (ADR-038). Off by default
 * ({@code tms.connectors.odoo.polling.enabled=false}): a deployment that turns it on is deciding that
 * TMS calls its customers' Odoo servers on a schedule. With it off, "Sincronizar ahora" on the
 * connector still works. The tick is short; how often each connector is actually polled is its
 * {@code next_poll_at}, which the poll interval sets.
 */
@Component
public class OdooPollScheduler {

    private static final Logger log = LoggerFactory.getLogger(OdooPollScheduler.class);

    private final OdooPollService polls;
    private final boolean enabled;

    public OdooPollScheduler(OdooPollService polls,
            @Value("${tms.connectors.odoo.polling.enabled:false}") boolean enabled) {
        this.polls = polls;
        this.enabled = enabled;
    }

    @Scheduled(fixedDelayString = "${tms.connectors.odoo.tick:30s}", initialDelayString = "${tms.connectors.odoo.tick:30s}")
    public void tick() {
        if (!enabled) {
            return;
        }
        try {
            int polled = polls.pollDue();
            if (polled > 0) {
                log.debug("Odoo connectors polled: {}", polled);
            }
        } catch (RuntimeException failure) {
            log.error("An Odoo poll pass failed; the next tick retries", failure);
        }
    }
}
