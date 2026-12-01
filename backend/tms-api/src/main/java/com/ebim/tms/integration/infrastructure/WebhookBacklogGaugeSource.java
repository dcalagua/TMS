package com.ebim.tms.integration.infrastructure;

import com.ebim.tms.shared.observability.OperationalGaugeSource;
import com.ebim.tms.shared.observability.OutboxBacklog;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The webhook outbox's backlog (V35) for {@code OperationalGaugeSampler}: deliveries waiting, due, and
 * how late the oldest due one is ({@code tms.outbox.*{outbox="webhook"}}).
 *
 * <p>Runs on the owner connection with no tenant bound, like {@code WebhookDeliveryQueue}'s claim, and
 * reads only counts and an age, over the predicate {@code ix_webhook_delivery_due} indexes.
 */
@Component
public class WebhookBacklogGaugeSource implements OperationalGaugeSource {

    static final String OUTBOX = "webhook";

    private final JdbcClient jdbc;

    public WebhookBacklogGaugeSource(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<GaugeReading> sample() {
        return OutboxBacklog.sample(jdbc, OUTBOX, "tms.webhook_delivery", "PENDING");
    }
}
