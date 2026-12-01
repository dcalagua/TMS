package com.ebim.tms.shared.observability;

import com.ebim.tms.shared.observability.OperationalGaugeSource.GaugeReading;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Samples every {@link OperationalGaugeSource} on a timer and publishes the readings as gauges
 * ({@code docs/operations/OBSERVABILITY.md} section 2, alert rules in {@code ops/monitoring/alerts.yml}).
 *
 * <p>On by default: the queries are a handful of counts over partial "due" indexes once a minute.
 * {@code TMS_OBSERVABILITY_GAUGES_ENABLED=false} switches it off without touching anything else.
 *
 * <p>A source that throws does not stop the others, and its gauges read {@code NaN} until it answers
 * again: a backlog figure from ten minutes ago, presented as current, is worse than an honest gap.
 */
@Component
@ConditionalOnProperty(prefix = "tms.observability.gauges", name = "enabled", havingValue = "true",
        matchIfMissing = true)
public class OperationalGaugeSampler {

    private static final Logger log = LoggerFactory.getLogger(OperationalGaugeSampler.class);

    private final ObjectProvider<OperationalGaugeSource> sources;
    private final MeterRegistry registry;

    /** Strong references: Micrometer holds a gauge's state object weakly. */
    private final Map<String, Holder> holders = new ConcurrentHashMap<>();

    /** Which gauges each source last published, so a failing source can blank exactly its own. */
    private final Map<String, List<String>> keysBySource = new ConcurrentHashMap<>();

    public OperationalGaugeSampler(ObjectProvider<OperationalGaugeSource> sources, MeterRegistry registry) {
        this.sources = sources;
        this.registry = registry;
    }

    @Scheduled(
            fixedDelayString = "${tms.observability.gauges.sample-interval:60s}",
            initialDelayString = "${tms.observability.gauges.initial-delay:30s}")
    public void sampleAll() {
        sources.orderedStream().forEach(this::sample);
    }

    void sample(OperationalGaugeSource source) {
        String sourceName = source.getClass().getName();
        try {
            List<GaugeReading> readings = source.sample();
            List<String> keys = readings.stream().map(this::publish).toList();
            keysBySource.put(sourceName, keys);
        } catch (RuntimeException failure) {
            keysBySource.getOrDefault(sourceName, List.of())
                    .forEach(key -> holders.computeIfPresent(key, (k, holder) -> holder.set(Double.NaN)));
            log.warn("Operational gauge source {} could not be sampled ({}); its gauges read NaN until it can",
                    source.getClass().getSimpleName(), failure.getClass().getSimpleName());
        }
    }

    private String publish(GaugeReading reading) {
        Tags tags = reading.tagKey() == null ? Tags.empty() : Tags.of(reading.tagKey(), reading.tagValue());
        String key = reading.metric() + tags;
        holders.computeIfAbsent(key, k -> {
            Holder holder = new Holder();
            Gauge.builder(reading.metric(), holder, Holder::get).tags(tags).register(registry);
            return holder;
        }).set(reading.value());
        return key;
    }

    /** Package-private for the unit test. */
    Double current(String metric, String tagKey, String tagValue) {
        Tags tags = tagKey == null ? Tags.empty() : Tags.of(tagKey, tagValue);
        Holder holder = holders.get(metric + tags);
        return holder == null ? null : holder.get();
    }

    private static final class Holder {

        private volatile double value = Double.NaN;

        double get() {
            return value;
        }

        Holder set(double newValue) {
            this.value = newValue;
            return this;
        }
    }
}
