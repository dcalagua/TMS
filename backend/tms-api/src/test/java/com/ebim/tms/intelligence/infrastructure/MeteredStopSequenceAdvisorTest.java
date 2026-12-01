package com.ebim.tms.intelligence.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ebim.tms.intelligence.application.AiAssistPort;
import com.ebim.tms.intelligence.application.AiAssistant;
import com.ebim.tms.intelligence.application.AiAvailability;
import com.ebim.tms.intelligence.application.AiBudgetExhaustedException;
import com.ebim.tms.intelligence.application.AiCompanySwitch;
import com.ebim.tms.intelligence.application.AiFeatureSwitches;
import com.ebim.tms.intelligence.application.AiFeatures;
import com.ebim.tms.intelligence.application.AiOutcome;
import com.ebim.tms.intelligence.application.AiProperties;
import com.ebim.tms.intelligence.application.AiRequest;
import com.ebim.tms.intelligence.application.AiResponseCache;
import com.ebim.tms.intelligence.application.AiResult;
import com.ebim.tms.intelligence.application.AiUsageLedger;
import com.ebim.tms.shared.api.FeatureNotConfiguredException;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort.AdviceFailedException;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort.StopSequenceAdvice;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort.StopSequenceQuestion;
import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** ADR-030's route assistant behind ADR-035's switches, budget and ledger, with no network and no database. */
class MeteredStopSequenceAdvisorTest {

    private static final UUID COMPANY = UUID.fromString("77777777-0000-4000-8000-0000000000a1");
    private static final CompanyScope SCOPE = new CompanyScope(COMPANY, "C1", "Company", "America/Lima",
            UUID.randomUUID(), "ORG", "Org", Set.of());
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T15:00:00Z"), ZoneOffset.UTC);
    private static final GeoPoint ORIGIN = GeoPoint.of(new BigDecimal("-12.0"), new BigDecimal("-77.0"));
    private static final GeoPoint STOP_1 = GeoPoint.of(new BigDecimal("-12.2"), new BigDecimal("-77.0"));
    private static final GeoPoint STOP_2 = GeoPoint.of(new BigDecimal("-12.1"), new BigDecimal("-77.0"));
    private static final StopSequenceQuestion QUESTION = new StopSequenceQuestion(ORIGIN, List.of(STOP_1, STOP_2),
            List.of(List.of(BigDecimal.ZERO, BigDecimal.TEN, BigDecimal.ONE),
                    List.of(BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.ONE),
                    List.of(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ZERO)));

    private AiAvailability installation = AiAvailability.ENABLED;
    private boolean companyOn = true;
    private long spentBefore;
    private final List<AiUsageLedger.Entry> entries = new ArrayList<>();
    private final AtomicInteger providerCalls = new AtomicInteger();
    private boolean providerConfigured = true;
    private List<Integer> answer = List.of(2, 1);
    private RuntimeException providerFailure;

    private final AiAssistPort port = new AiAssistPort() {
        @Override
        public AiAvailability availability() {
            return installation;
        }

        @Override
        public String model() {
            return "installation-model";
        }

        @Override
        public AiResult complete(AiRequest request) {
            throw new AssertionError("the route assistant must not call AiAssistPort");
        }
    };

    private final AiCompanySwitch companySwitch = new AiCompanySwitch() {
        @Override
        public boolean isEnabled(UUID companyId) {
            return companyOn;
        }

        @Override
        public void setEnabled(UUID companyId, boolean enabled, UUID actorId) {
            companyOn = enabled;
        }
    };

    private final AiUsageLedger ledger = new AiUsageLedger() {
        @Override
        public long tokensSince(UUID companyId, Instant since) {
            return spentBefore + entries.stream().mapToLong(entry -> entry.inputTokens() + entry.outputTokens()).sum();
        }

        @Override
        public void record(Entry entry) {
            entries.add(entry);
        }
    };

    private final StopSequenceAdvisorPort provider = new StopSequenceAdvisorPort() {
        @Override
        public void requireAvailable(CompanyScope scope) {
            if (!providerConfigured) {
                throw new FeatureNotConfiguredException("no key");
            }
        }

        @Override
        public StopSequenceAdvice advise(CompanyScope scope, StopSequenceQuestion question) {
            providerCalls.incrementAndGet();
            if (providerFailure != null) {
                throw providerFailure;
            }
            return new StopSequenceAdvice(answer, "Primero la parada 2.", "claude-opus-5-5", 1000, 250);
        }
    };

    private MeteredStopSequenceAdvisor advisor() {
        AiProperties properties = new AiProperties(true, "claude-opus-5-5", "low", 4000, 5000, null, null, true, null);
        AiAssistant assistant = new AiAssistant(port, companySwitch, ledger, new AiResponseCache(properties, CLOCK),
                properties, new AuditActorProvider(), CLOCK, AiFeatureSwitches.allOn(),
                new io.micrometer.core.instrument.simple.SimpleMeterRegistry());
        return new MeteredStopSequenceAdvisor(assistant, provider);
    }

    @Test
    @DisplayName("an answer is passed through unchanged and metered with the tokens the provider reported")
    void answerIsMetered() {
        StopSequenceAdvice advice = advisor().advise(SCOPE, QUESTION);

        assertThat(advice.sequence()).containsExactly(2, 1);
        assertThat(entries).singleElement().satisfies(entry -> {
            assertThat(entry.companyId()).isEqualTo(COMPANY);
            assertThat(entry.feature()).isEqualTo(AiFeatures.ROUTE_STOP_SEQUENCE);
            assertThat(entry.model()).isEqualTo("claude-opus-5-5");
            assertThat(entry.inputTokens()).isEqualTo(1000);
            assertThat(entry.outputTokens()).isEqualTo(250);
            assertThat(entry.outcome()).isEqualTo(AiOutcome.OK);
            assertThat(entry.durationMs()).isNotNull();
        });
    }

    @Test
    @DisplayName("an answer that is not a permutation is still returned - the caller refuses it - but metered FAILED")
    void unusableAnswerIsMeteredFailed() {
        answer = List.of(1, 1);

        assertThat(advisor().advise(SCOPE, QUESTION).sequence()).containsExactly(1, 1);
        assertThat(entries).singleElement().extracting(AiUsageLedger.Entry::outcome).isEqualTo(AiOutcome.FAILED);
    }

    @Test
    @DisplayName("a refusal is rethrown as it came and metered REFUSED at its price")
    void refusalIsMeteredAtItsPrice() {
        providerFailure = new AdviceFailedException(AdviceFailedException.Reason.REFUSED, "declined", "claude-opus-5-5",
                300, 10, null);

        assertThatThrownBy(() -> advisor().advise(SCOPE, QUESTION)).isSameAs(providerFailure);
        assertThat(entries).singleElement().satisfies(entry -> {
            assertThat(entry.outcome()).isEqualTo(AiOutcome.REFUSED);
            assertThat(entry.inputTokens() + entry.outputTokens()).isEqualTo(310);
        });
    }

    @Test
    @DisplayName("AI off for the company: 503 that says so, the provider is not asked, nothing metered")
    void companyOff() {
        companyOn = false;

        assertThatThrownBy(() -> advisor().requireAvailable(SCOPE))
                .isInstanceOf(FeatureNotConfiguredException.class).hasMessageContaining("this company");
        assertThatThrownBy(() -> advisor().advise(SCOPE, QUESTION))
                .isInstanceOf(FeatureNotConfiguredException.class).hasMessageContaining("this company");
        assertThat(providerCalls).hasValue(0);
        assertThat(entries).isEmpty();
    }

    @Test
    @DisplayName("AI off for the installation, or no key: 503, the provider is not asked, nothing metered")
    void installationOffOrNoKey() {
        installation = AiAvailability.INSTALLATION_DISABLED;
        assertThatThrownBy(() -> advisor().advise(SCOPE, QUESTION))
                .isInstanceOf(FeatureNotConfiguredException.class).hasMessageContaining("installation");

        installation = AiAvailability.ENABLED;
        providerConfigured = false;
        assertThatThrownBy(() -> advisor().advise(SCOPE, QUESTION)).isInstanceOf(FeatureNotConfiguredException.class);

        assertThat(providerCalls).hasValue(0);
        assertThat(entries).isEmpty();
    }

    @Test
    @DisplayName("budget spent: 429, the provider is not asked, the refusal is metered BUDGET_EXHAUSTED")
    void budgetExhausted() {
        spentBefore = 5000;

        assertThatThrownBy(() -> advisor().advise(SCOPE, QUESTION)).isInstanceOf(AiBudgetExhaustedException.class);
        assertThat(providerCalls).hasValue(0);
        assertThat(entries).singleElement().satisfies(entry -> {
            assertThat(entry.feature()).isEqualTo(AiFeatures.ROUTE_STOP_SEQUENCE);
            assertThat(entry.outcome()).isEqualTo(AiOutcome.BUDGET_EXHAUSTED);
        });
    }
}
