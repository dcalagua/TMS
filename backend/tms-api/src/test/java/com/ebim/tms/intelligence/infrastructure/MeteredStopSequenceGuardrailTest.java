package com.ebim.tms.intelligence.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ebim.tms.intelligence.application.AiAssistPort;
import com.ebim.tms.intelligence.application.AiAssistant;
import com.ebim.tms.intelligence.application.AiAvailability;
import com.ebim.tms.intelligence.application.AiCompanySwitch;
import com.ebim.tms.intelligence.application.AiFeatureSwitches;
import com.ebim.tms.intelligence.application.AiFeatures;
import com.ebim.tms.intelligence.application.AiProperties;
import com.ebim.tms.intelligence.application.AiRequest;
import com.ebim.tms.intelligence.application.AiResponseCache;
import com.ebim.tms.intelligence.application.AiResult;
import com.ebim.tms.intelligence.application.AiUsageLedger;
import com.ebim.tms.shared.api.FeatureNotConfiguredException;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort;
import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** ADR-030's route assistant behind the kill switch, and its rationale cleaned before the dispatcher reads it. */
class MeteredStopSequenceGuardrailTest {

    private static final CompanyScope SCOPE = new CompanyScope(UUID.randomUUID(), "C1", "Company", "America/Lima",
            UUID.randomUUID(), "O1", "Org", Set.of());
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-30T15:00:00Z"), ZoneOffset.UTC);
    private static final GeoPoint POINT = new GeoPoint(new BigDecimal("-12.0"), new BigDecimal("-77.0"));
    private static final StopSequenceAdvisorPort.StopSequenceQuestion QUESTION =
            new StopSequenceAdvisorPort.StopSequenceQuestion(POINT, List.of(POINT, POINT), List.of(
                    List.of(BigDecimal.ZERO, BigDecimal.ONE, BigDecimal.TEN),
                    List.of(BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ONE),
                    List.of(BigDecimal.TEN, BigDecimal.ONE, BigDecimal.ZERO)));

    private final AtomicInteger providerCalls = new AtomicInteger();

    private MeteredStopSequenceAdvisor advisor(AiFeatureSwitches switches, String rationale) {
        AiAssistPort port = new AiAssistPort() {
            @Override
            public AiAvailability availability() {
                return AiAvailability.ENABLED;
            }

            @Override
            public String model() {
                return "claude-opus-5-5";
            }

            @Override
            public AiResult complete(AiRequest request) {
                throw new UnsupportedOperationException();
            }
        };
        AiCompanySwitch on = new AiCompanySwitch() {
            @Override
            public boolean isEnabled(UUID companyId) {
                return true;
            }

            @Override
            public void setEnabled(UUID companyId, boolean enabled, UUID actorId) {
            }
        };
        AiUsageLedger ledger = new AiUsageLedger() {
            @Override
            public long tokensSince(UUID companyId, Instant since) {
                return 0;
            }

            @Override
            public void record(Entry entry) {
            }
        };
        AiProperties properties = AiProperties.defaults();
        AiAssistant assistant = new AiAssistant(port, on, ledger, new AiResponseCache(properties, CLOCK), properties,
                new AuditActorProvider(), CLOCK, switches, new io.micrometer.core.instrument.simple.SimpleMeterRegistry());
        StopSequenceAdvisorPort provider = new StopSequenceAdvisorPort() {
            @Override
            public void requireAvailable(CompanyScope scope) {
            }

            @Override
            public StopSequenceAdvice advise(CompanyScope scope, StopSequenceQuestion question) {
                providerCalls.incrementAndGet();
                return new StopSequenceAdvice(List.of(2, 1), rationale, "claude-opus-5-5", 500, 80);
            }
        };
        return new MeteredStopSequenceAdvisor(assistant, provider);
    }

    @Test
    @DisplayName("switched off by the operator: 503 feature-not-configured naming the switch, no provider call")
    void killSwitch() {
        MeteredStopSequenceAdvisor advisor = advisor(AiFeatureSwitches.withDisabled(AiFeatures.ROUTE_STOP_SEQUENCE), "x");

        assertThatThrownBy(() -> advisor.advise(SCOPE, QUESTION)).isInstanceOf(FeatureNotConfiguredException.class)
                .hasMessageContaining("tms.ai.features.route-stop-sequence.enabled");
        assertThat(providerCalls).hasValue(0);
    }

    @Test
    @DisplayName("the rationale reaches the dispatcher without links or markup")
    void rationaleCleaned() {
        StopSequenceAdvisorPort.StopSequenceAdvice advice = advisor(AiFeatureSwitches.allOn(),
                "Primero la parada 2. <b>Detalle</b> en https://rutas.example/plan").advise(SCOPE, QUESTION);

        assertThat(advice.rationale()).startsWith("Primero la parada 2.").doesNotContain("rutas.example", "<b>");
        assertThat(advice.sequence()).containsExactly(2, 1);
    }
}
