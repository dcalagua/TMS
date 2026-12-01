package com.ebim.tms.shared.observability;

import java.util.List;

/**
 * A module's answer to "how far behind is it?", read by {@link OperationalGaugeSampler} off the
 * request path and published as gauges.
 *
 * <p><b>Why gauges are sampled rather than computed on scrape.</b> A gauge that runs a query when the
 * scraper asks for it puts the database on the scrape path: a slow or unreachable database then makes
 * the metrics endpoint time out, and the one moment somebody needs the numbers is the moment they
 * stop arriving. Sampling on a timer keeps the scrape a memory read, and a sample that fails reports
 * {@code NaN} instead of a stale figure.
 *
 * <p>The owning module writes the query, because the table is its own (ModuleBoundaryTest): {@code
 * shared} only schedules, holds and publishes. Every reading is a count or an age across all tenants -
 * never a company id, an amount or a name, because {@code /actuator/prometheus} is read by a machine
 * that is not a tenant.
 */
public interface OperationalGaugeSource {

    /** Rows of an outbox waiting for their first or next attempt, due or backing off. Tag: {@code outbox}. */
    String OUTBOX_PENDING_METRIC = "tms.outbox.pending";

    /** Rows of an outbox whose attempt time has passed: what the dispatcher has not reached yet. */
    String OUTBOX_DUE_METRIC = "tms.outbox.due";

    /**
     * Seconds since the oldest due row became due; {@code 0} when nothing is due. The dispatcher's lag:
     * it grows when the dispatcher is stopped, slow, or switched off while rows keep arriving.
     */
    String OUTBOX_LAG_METRIC = "tms.outbox.lag";

    /**
     * Readings to publish. Called on a scheduler thread with no tenant bound, so the statements run on
     * the owner connection and must name their rows explicitly (as the outbox claims already do).
     *
     * @return one reading per gauge; an exception makes every gauge of this source {@code NaN} until
     *         the next sample succeeds
     */
    List<GaugeReading> sample();

    /** One gauge value. {@code tagKey}/{@code tagValue} may both be null for an untagged gauge. */
    record GaugeReading(String metric, String tagKey, String tagValue, double value) {

        public static GaugeReading of(String metric, double value) {
            return new GaugeReading(metric, null, null, value);
        }

        public static GaugeReading tagged(String metric, String tagKey, String tagValue, double value) {
            return new GaugeReading(metric, tagKey, tagValue, value);
        }
    }
}
