package com.ebim.tms.intelligence.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ebim.tms.intelligence.application.port.AiAssistPort;
import com.ebim.tms.intelligence.application.port.AiCompanySwitch;
import com.ebim.tms.intelligence.application.port.AiUsageLedger;
import com.ebim.tms.intelligence.domain.AiAvailability;
import com.ebim.tms.intelligence.domain.AiContent;
import com.ebim.tms.intelligence.domain.AiEffort;
import com.ebim.tms.intelligence.domain.AiFeatures;
import com.ebim.tms.intelligence.domain.AiOutcome;
import com.ebim.tms.intelligence.domain.AiRequest;
import com.ebim.tms.intelligence.domain.AiResult;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiAssistantTest {

    private static final UUID COMPANY = UUID.fromString("77777777-0000-4000-8000-000000000001");
    private static final CompanyScope SCOPE = new CompanyScope(COMPANY, "C1", "Company", "America/Lima",
            UUID.randomUUID(), "ORG", "Org", Set.of());
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T15:00:00Z"), ZoneOffset.UTC);
    private static final AiRequest REQUEST = AiRequest.structured(AiFeatures.CONTROL_TOWER_BRIEFING, "system",
            "facts", null, "situation-1");

    /** A scripted model. */
    private static final class FakePort implements AiAssistPort {
        AiAvailability availability = AiAvailability.ENABLED;
        AiResult answer = AiResult.ok("{\"summary\":\"ok\"}", "claude-opus-5-5", 100, 50);
        RuntimeException failure;
        final AtomicInteger calls = new AtomicInteger();

        @Override
        public AiAvailability availability() {
            return availability;
        }

        @Override
        public String model() {
            return "claude-opus-5-5";
        }

        @Override
        public AiResult complete(AiRequest request) {
            calls.incrementAndGet();
            if (failure != null) {
                throw failure;
            }
            return answer;
        }
    }

    private static final class FakeSwitch implements AiCompanySwitch {
        final Set<UUID> enabled = new HashSet<>();

        @Override
        public boolean isEnabled(UUID companyId) {
            return enabled.contains(companyId);
        }

        @Override
        public void setEnabled(UUID companyId, boolean on, UUID actorId) {
            if (on) {
                enabled.add(companyId);
            } else {
                enabled.remove(companyId);
            }
        }
    }

    private static final class FakeLedger implements AiUsageLedger {
        final List<Entry> entries = new ArrayList<>();
        long spentBefore;

        @Override
        public long tokensSince(UUID companyId, Instant since) {
            assertThat(since).isEqualTo(Instant.parse("2026-12-01T00:00:00Z"));
            return spentBefore + entries.stream().filter(entry -> entry.companyId().equals(companyId))
                    .mapToLong(entry -> entry.inputTokens() + entry.outputTokens()).sum();
        }

        @Override
        public long carrierTokensSince(UUID companyId, UUID carrierId, Instant since) {
            return entries.stream().filter(entry -> entry.companyId().equals(companyId)
                            && carrierId.equals(entry.carrierId()))
                    .mapToLong(entry -> entry.inputTokens() + entry.outputTokens()).sum();
        }

        @Override
        public void record(Entry entry) {
            entries.add(entry);
        }
    }

    private final FakePort port = new FakePort();
    private final FakeSwitch companySwitch = new FakeSwitch();
    private final FakeLedger ledger = new FakeLedger();

    private AiAssistant assistant(long budget) {
        AiProperties properties = new AiProperties(true, "claude-opus-5-5", "low", 4000, budget, null, null, true, null);
        return new AiAssistant(port, companySwitch, ledger, new AiResponseCache(properties, CLOCK), properties,
                new AuditActorProvider(), CLOCK, AiFeatureSwitches.allOn(),
                new io.micrometer.core.instrument.simple.SimpleMeterRegistry());
    }

    @Test
    @DisplayName("installation off: DISABLED, no call, nothing metered")
    void installationOff() {
        port.availability = AiAvailability.INSTALLATION_DISABLED;
        companySwitch.enabled.add(COMPANY);

        AiResult result = assistant(1000).complete(SCOPE, REQUEST);

        assertThat(result.outcome()).isEqualTo(AiOutcome.DISABLED);
        assertThat(result.reason()).isEqualTo("INSTALLATION_DISABLED");
        assertThat(port.calls).hasValue(0);
        assertThat(ledger.entries).isEmpty();
    }

    @Test
    @DisplayName("company off: DISABLED with COMPANY_DISABLED, no call")
    void companyOff() {
        AiAssistant assistant = assistant(1000);

        assertThat(assistant.availability(SCOPE)).isEqualTo(AiAvailability.COMPANY_DISABLED);
        assertThat(assistant.complete(SCOPE, REQUEST).reason()).isEqualTo("COMPANY_DISABLED");
        assertThat(port.calls).hasValue(0);
    }

    @Test
    @DisplayName("a call is metered with the provider's tokens; the same situation is then served from cache")
    void meteredThenCached() {
        companySwitch.enabled.add(COMPANY);
        AiAssistant assistant = assistant(10_000);

        AiResult first = assistant.complete(SCOPE, REQUEST);
        AiResult second = assistant.complete(SCOPE, REQUEST);

        assertThat(first.isOk()).isTrue();
        assertThat(first.cached()).isFalse();
        assertThat(second.cached()).isTrue();
        assertThat(second.text()).isEqualTo(first.text());
        assertThat(port.calls).hasValue(1);
        assertThat(ledger.entries).singleElement().satisfies(entry -> {
            assertThat(entry.companyId()).isEqualTo(COMPANY);
            assertThat(entry.feature()).isEqualTo(AiFeatures.CONTROL_TOWER_BRIEFING);
            assertThat(entry.inputTokens()).isEqualTo(100);
            assertThat(entry.outputTokens()).isEqualTo(50);
            assertThat(entry.outcome()).isEqualTo(AiOutcome.OK);
        });
        assertThat(assistant.tokensUsedToday(SCOPE)).isEqualTo(150);
    }

    @Test
    @DisplayName("a failed answer is metered but never cached")
    void failuresAreNotCached() {
        companySwitch.enabled.add(COMPANY);
        port.answer = AiResult.notOk(AiOutcome.REFUSED, "claude-opus-5-5", 80, 0, "refusal");
        AiAssistant assistant = assistant(10_000);

        assistant.complete(SCOPE, REQUEST);
        assistant.complete(SCOPE, REQUEST);

        assertThat(port.calls).hasValue(2);
        assertThat(ledger.entries).extracting(AiUsageLedger.Entry::outcome)
                .containsExactly(AiOutcome.REFUSED, AiOutcome.REFUSED);
    }

    @Test
    @DisplayName("a spent budget refuses with 429-style problem and records the refusal")
    void budgetExhausted() {
        companySwitch.enabled.add(COMPANY);
        ledger.spentBefore = 1000;

        assertThatThrownBy(() -> assistant(1000).complete(SCOPE, REQUEST))
                .isInstanceOf(AiBudgetExhaustedException.class)
                .hasMessageContaining("00:00 UTC");
        assertThat(port.calls).hasValue(0);
        assertThat(ledger.entries).singleElement()
                .satisfies(entry -> assertThat(entry.outcome()).isEqualTo(AiOutcome.BUDGET_EXHAUSTED));
    }

    @Test
    @DisplayName("security review NS-06: a call in flight reserves its tokens, so concurrent calls cannot all pass one budget")
    void inFlightCallsReserveTheBudget() throws Exception {
        companySwitch.enabled.add(COMPANY);
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AiAssistPort blocking = new AiAssistPort() {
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
                entered.countDown();
                try {
                    release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                return AiResult.ok("{}", "claude-opus-5-5", 100, 50);
            }
        };
        AiProperties properties = new AiProperties(true, "claude-opus-5-5", "low", 4000, 10_000, null, null, true, null);
        AiAssistant assistant = new AiAssistant(blocking, companySwitch, ledger, new AiResponseCache(properties, CLOCK),
                properties, new AuditActorProvider(), CLOCK, AiFeatureSwitches.allOn(),
                new io.micrometer.core.instrument.simple.SimpleMeterRegistry());

        Thread first = new Thread(() -> assistant.complete(SCOPE, REQUEST));
        first.start();
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();

        // Nothing is in the ledger yet, but the first call holds a reservation larger than what is left.
        AiRequest other = AiRequest.structured(AiFeatures.CONTROL_TOWER_BRIEFING, "system", "facts", null,
                "situation-2");
        assertThatThrownBy(() -> assistant.complete(SCOPE, other)).isInstanceOf(AiBudgetExhaustedException.class);

        release.countDown();
        first.join(5_000);
        // Released once metered: the next call is judged on what was actually spent.
        AiRequest third = AiRequest.structured(AiFeatures.CONTROL_TOWER_BRIEFING, "system", "facts", null,
                "situation-3");
        assertThat(assistant.complete(SCOPE, third).isOk()).isTrue();
    }

    @Test
    @DisplayName("security review NS-06: a carrier-portal caller is held to its own share as well as the company's total")
    void carrierHasItsOwnShare() {
        companySwitch.enabled.add(COMPANY);
        UUID carrier = UUID.randomUUID();
        CompanyScope carrierScope = new CompanyScope(COMPANY, "C1", "Company", "America/Lima", SCOPE.organizationId(),
                "ORG", "Org", Set.of(), carrier);
        AiAssistant assistant = assistant(10_000);
        ledger.record(new AiUsageLedger.Entry(COMPANY, AiFeatures.DRIVER_INCIDENT_ASSIST, "m", 2_400, 100,
                AiOutcome.OK, null, 10, carrier));

        // 2500 of 10000 spent by this carrier: its 25% share is gone, though the company has room.
        assertThatThrownBy(() -> assistant.complete(carrierScope, REQUEST))
                .isInstanceOf(AiBudgetExhaustedException.class);
        // The office is not held to the carrier's share.
        assertThat(assistant.complete(SCOPE, REQUEST).isOk()).isTrue();
    }

    @Test
    @DisplayName("budget 0 means no ceiling")
    void noCeiling() {
        companySwitch.enabled.add(COMPANY);
        ledger.spentBefore = 9_999_999;
        assertThat(assistant(0).complete(SCOPE, REQUEST).isOk()).isTrue();
    }

    @Test
    @DisplayName("a port that throws anyway yields FAILED, never an exception to the feature")
    void portThrows() {
        companySwitch.enabled.add(COMPANY);
        port.failure = new IllegalStateException("boom with prompt text inside");

        AiResult result = assistant(10_000).complete(SCOPE, REQUEST);

        assertThat(result.outcome()).isEqualTo(AiOutcome.FAILED);
        assertThat(result.reason()).isEqualTo("IllegalStateException");
        assertThat(ledger.entries).singleElement()
                .satisfies(entry -> assertThat(entry.outcome()).isEqualTo(AiOutcome.FAILED));
    }

    @Test
    @DisplayName("a request's string form never carries the prompt")
    void requestToStringIsSafe() {
        AiRequest request = AiRequest.structured(AiFeatures.CONTROL_TOWER_BRIEFING, "secret system prompt",
                "tenant facts SH-000123", null, null);
        assertThat(request.toString()).doesNotContain("secret", "SH-000123");
        assertThat(AiContent.image("image/png", "AAAA").toString()).doesNotContain("AAAA");
    }

    @Test
    @DisplayName("feature codes are shape-checked like the ledger's constraint")
    void featureShape() {
        assertThat(AiFeatures.isValid("POD_PHOTO_CHECK")).isTrue();
        assertThat(AiFeatures.isValid("pod-photo")).isFalse();
        assertThatThrownBy(() -> AiRequest.structured("bad code", "s", "u", null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("the properties never print the API key")
    void propertiesHideTheKey() {
        AiProperties properties = new AiProperties(true, null, null, 0, -5, null, null, true,
                new AiProperties.Anthropic("sk-ant-very-secret"));
        assertThat(properties.toString()).doesNotContain("sk-ant").contains("<set>");
        assertThat(properties.model()).isEqualTo("claude-opus-5-5");
        assertThat(properties.dailyTokenBudget()).isZero();
        assertThat(properties.defaultEffort()).isEqualTo(AiEffort.LOW);
    }
}
