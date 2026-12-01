package com.ebim.tms.tracking.infrastructure;

import com.ebim.tms.shared.observability.OperationalGaugeSource;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * GPS vendor connections whose circuit is open right now (V85, {@code failures-to-open} failures in a
 * row): {@code tms.gps.circuits.open}. A connection stays this way for {@code open-for} and is retried
 * after, so a value that never returns to zero is a credential or an endpoint somebody has to fix.
 *
 * <p>A count across tenants on the owner connection, like {@link GpsPollClaims}' claim. The table holds
 * one row per vendor account, so this is never a large read.
 */
@Component
public class GpsCircuitGaugeSource implements OperationalGaugeSource {

    static final String CIRCUITS_OPEN_METRIC = "tms.gps.circuits.open";

    private final JdbcClient jdbc;

    public GpsCircuitGaugeSource(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<GaugeReading> sample() {
        long open = jdbc.sql("SELECT count(*) FROM tms.gps_provider_connection WHERE circuit_open_until > now()")
                .query(Long.class)
                .single();
        return List.of(GaugeReading.of(CIRCUITS_OPEN_METRIC, open));
    }
}
