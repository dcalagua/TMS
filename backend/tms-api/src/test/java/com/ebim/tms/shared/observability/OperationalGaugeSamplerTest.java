package com.ebim.tms.shared.observability;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.shared.observability.OperationalGaugeSource.GaugeReading;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

class OperationalGaugeSamplerTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    @Test
    @DisplayName("readings become gauges, and a later sample replaces the value")
    void publishesAndUpdates() {
        double[] value = {3};
        OperationalGaugeSource source = () -> List.of(
                GaugeReading.tagged(OperationalGaugeSource.OUTBOX_PENDING_METRIC, "outbox", "webhook", value[0]));
        OperationalGaugeSampler sampler = sampler(source);

        sampler.sampleAll();
        assertThat(registry.get("tms.outbox.pending").tag("outbox", "webhook").gauge().value()).isEqualTo(3);

        value[0] = 7;
        sampler.sampleAll();
        assertThat(registry.get("tms.outbox.pending").tag("outbox", "webhook").gauge().value()).isEqualTo(7);
    }

    @Test
    @DisplayName("a failing source reads NaN - never its last value - and does not stop the others")
    void failureBlanksOnlyThatSource() {
        AtomicBoolean broken = new AtomicBoolean(false);
        OperationalGaugeSource flaky = () -> {
            if (broken.get()) {
                throw new IllegalStateException("database unreachable");
            }
            return List.of(GaugeReading.of("tms.gps.circuits.open", 2));
        };
        OperationalGaugeSource healthy = () -> List.of(
                GaugeReading.tagged(OperationalGaugeSource.OUTBOX_DUE_METRIC, "outbox", "driver_push", 1));
        OperationalGaugeSampler sampler = sampler(flaky, healthy);

        sampler.sampleAll();
        assertThat(sampler.current("tms.gps.circuits.open", null, null)).isEqualTo(2);

        broken.set(true);
        sampler.sampleAll();
        assertThat(sampler.current("tms.gps.circuits.open", null, null)).isNaN();
        assertThat(sampler.current("tms.outbox.due", "outbox", "driver_push")).isEqualTo(1);
    }

    @Test
    @DisplayName("the shared outbox statement refuses anything that is not a plain table name and status")
    void outboxStatementRefusesInjectedNames() {
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> OutboxBacklog.sample(null, "x", "tms.webhook_delivery; DROP TABLE x", "PENDING"))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> OutboxBacklog.sample(null, "x", "tms.webhook_delivery", "PENDING' OR '1'='1"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private OperationalGaugeSampler sampler(OperationalGaugeSource... sources) {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        for (int i = 0; i < sources.length; i++) {
            beans.addBean("source" + i, sources[i]);
        }
        return new OperationalGaugeSampler(beans.getBeanProvider(OperationalGaugeSource.class), registry);
    }
}
