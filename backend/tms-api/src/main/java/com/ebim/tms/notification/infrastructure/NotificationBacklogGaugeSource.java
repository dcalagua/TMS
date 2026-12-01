package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.shared.observability.OperationalGaugeSource;
import com.ebim.tms.shared.observability.OutboxBacklog;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The backlog of this module's two outboxes for {@code OperationalGaugeSampler}: customer notifications
 * (V80, {@code outbox="customer_notification"}) and driver pushes (V88, {@code outbox="driver_push"}).
 *
 * <p>Owner connection, no tenant bound - the same footing as {@link CustomerNotificationOutbox} and
 * {@link DriverPushOutbox} claim on - and only counts and an age, over the predicates their partial
 * {@code *_due} indexes cover.
 */
@Component
public class NotificationBacklogGaugeSource implements OperationalGaugeSource {

    static final String CUSTOMER_NOTIFICATION = "customer_notification";
    static final String DRIVER_PUSH = "driver_push";

    private final JdbcClient jdbc;

    public NotificationBacklogGaugeSource(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<GaugeReading> sample() {
        List<GaugeReading> readings = new ArrayList<>(
                OutboxBacklog.sample(jdbc, CUSTOMER_NOTIFICATION, "tms.customer_notification", "QUEUED"));
        readings.addAll(OutboxBacklog.sample(jdbc, DRIVER_PUSH, "tms.driver_push", "QUEUED"));
        return readings;
    }
}
