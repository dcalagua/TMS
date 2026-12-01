package com.ebim.tms.shared.observability;

import com.ebim.tms.shared.observability.OperationalGaugeSource.GaugeReading;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The backlog statement every outbox in TMS shares, because they share a shape (V35, V80, V88): a
 * {@code status} whose pending value means "not finished", and a {@code next_attempt_at} that is the
 * queue. Each has a partial index on {@code next_attempt_at WHERE status = <pending>}, which is what
 * this statement reads.
 *
 * <p>The owning module names its own table: this class only spares three modules the same SQL.
 */
public final class OutboxBacklog {

    /** A schema-qualified identifier or a status literal: never input, but checked anyway. */
    private static final Pattern IDENTIFIER = Pattern.compile("[a-z_]+\\.[a-z_]+");
    private static final Pattern STATUS = Pattern.compile("[A-Z_]+");

    private OutboxBacklog() {
    }

    /**
     * @param outbox        the {@code outbox} tag value, e.g. {@code webhook}
     * @param table         the schema-qualified table, e.g. {@code tms.webhook_delivery}
     * @param pendingStatus the status of a row still to send, e.g. {@code PENDING}
     */
    public static List<GaugeReading> sample(JdbcClient jdbc, String outbox, String table, String pendingStatus) {
        if (!IDENTIFIER.matcher(table).matches() || !STATUS.matcher(pendingStatus).matches()) {
            throw new IllegalArgumentException("Not an outbox table/status: " + table + "/" + pendingStatus);
        }
        return jdbc.sql("SELECT count(*) AS pending,"
                        + " count(*) FILTER (WHERE next_attempt_at <= now()) AS due,"
                        + " coalesce(extract(epoch FROM now() - min(next_attempt_at)"
                        + " FILTER (WHERE next_attempt_at <= now())), 0) AS lag_seconds"
                        + " FROM " + table + " WHERE status = '" + pendingStatus + "'")
                .query((rs, row) -> List.of(
                        GaugeReading.tagged(OperationalGaugeSource.OUTBOX_PENDING_METRIC, "outbox", outbox,
                                rs.getLong("pending")),
                        GaugeReading.tagged(OperationalGaugeSource.OUTBOX_DUE_METRIC, "outbox", outbox,
                                rs.getLong("due")),
                        GaugeReading.tagged(OperationalGaugeSource.OUTBOX_LAG_METRIC, "outbox", outbox,
                                rs.getDouble("lag_seconds"))))
                .single();
    }
}
