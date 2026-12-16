package com.ebim.tms.intelligence.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.intelligence.application.port.AiAssistPort;
import com.ebim.tms.intelligence.application.port.AiCompanySwitch;
import com.ebim.tms.intelligence.application.port.AiUsageLedger;
import com.ebim.tms.intelligence.domain.AiAvailability;
import com.ebim.tms.intelligence.domain.AiFeatures;
import com.ebim.tms.intelligence.domain.AiMessage;
import com.ebim.tms.intelligence.domain.AiNarrationStatus;
import com.ebim.tms.intelligence.domain.AiOutcome;
import com.ebim.tms.intelligence.domain.AiRequest;
import com.ebim.tms.intelligence.domain.AiResult;
import com.ebim.tms.intelligence.domain.AiTurn;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code tms.ai.features.<code>.enabled}: switching one feature off stops that feature only - before any
 * call, with nothing metered - and leaves every other feature and the company switch alone.
 */
class AiFeatureKillSwitchTest {

    private static final CompanyScope SCOPE = new CompanyScope(UUID.randomUUID(), "C1", "Company", "America/Lima",
            UUID.randomUUID(), "O1", "Org", Set.of());
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-30T15:00:00Z"), ZoneOffset.UTC);

    private final AtomicInteger calls = new AtomicInteger();
    private final List<AiUsageLedger.Entry> metered = new ArrayList<>();

    private AiAssistant assistant(AiFeatureSwitches switches) {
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
                calls.incrementAndGet();
                return AiResult.ok("{}", "claude-opus-5-5", 10, 5);
            }

            @Override
            public AiTurn converse(AiConversationRequest request) {
                calls.incrementAndGet();
                return AiTurn.answer("ok", "claude-opus-5-5", 10, 5);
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
                metered.add(entry);
            }
        };
        AiProperties properties = AiProperties.defaults();
        return new AiAssistant(port, on, ledger, new AiResponseCache(properties, CLOCK), properties,
                new AuditActorProvider(), CLOCK, switches, new io.micrometer.core.instrument.simple.SimpleMeterRegistry());
    }

    @Test
    @DisplayName("a switched-off feature answers FEATURE_DISABLED without calling or metering; the others still run")
    void oneFeatureOff() {
        AiAssistant assistant = assistant(AiFeatureSwitches.withDisabled(AiFeatures.ORDER_INTAKE));

        assertThat(assistant.availability(SCOPE, AiFeatures.ORDER_INTAKE)).isEqualTo(AiAvailability.FEATURE_DISABLED);
        assertThat(assistant.availability(SCOPE, AiFeatures.DOCUMENT_READER)).isEqualTo(AiAvailability.ENABLED);
        assertThat(assistant.availability(SCOPE)).isEqualTo(AiAvailability.ENABLED);
        assertThat(assistant.isFeatureEnabled(AiFeatures.ORDER_INTAKE)).isFalse();

        AiResult refused = assistant.complete(SCOPE, AiRequest.structured(AiFeatures.ORDER_INTAKE, "s", "u", null, null));
        assertThat(refused.outcome()).isEqualTo(AiOutcome.DISABLED);
        assertThat(AiNarrationStatus.of(refused)).isEqualTo(AiNarrationStatus.FEATURE_DISABLED);
        assertThat(calls).hasValue(0);
        assertThat(metered).isEmpty();

        AiResult other = assistant.complete(SCOPE, AiRequest.structured(AiFeatures.DOCUMENT_READER, "s", "u", null, null));
        assertThat(other.isOk()).isTrue();
        assertThat(calls).hasValue(1);
    }

    @Test
    @DisplayName("the tool conversation honours the switch too")
    void conversationOff() {
        AiAssistant assistant = assistant(AiFeatureSwitches.withDisabled(AiFeatures.ASK_TMS));

        AiTurn turn = assistant.converse(SCOPE, new AiConversationRequest(AiFeatures.ASK_TMS, "s",
                List.of(AiMessage.user("¿hola?")), List.of(), false, null, null));

        assertThat(turn.outcome()).isEqualTo(AiOutcome.DISABLED);
        assertThat(turn.reason()).isEqualTo("FEATURE_DISABLED");
        assertThat(calls).hasValue(0);
    }

    @Test
    @DisplayName("keys are matched loosely: ORDER_INTAKE, order-intake and orderintake are one switch")
    void looseKeys() {
        for (String key : List.of("ORDER_INTAKE", "order-intake", "orderintake", "Order_Intake")) {
            AiFeatureSwitches switches = new AiFeatureSwitches(Map.of(key, new AiFeatureSwitches.Toggle(false)));
            assertThat(switches.isEnabled(AiFeatures.ORDER_INTAKE)).as(key).isFalse();
            assertThat(switches.isEnabled(AiFeatures.ASK_TMS)).as(key).isTrue();
        }
        assertThat(AiFeatureSwitches.allOn().isEnabled(AiFeatures.ORDER_INTAKE)).isTrue();
        assertThat(new AiFeatureSwitches(null).isEnabled(AiFeatures.ORDER_INTAKE)).isTrue();
    }

    @Test
    @DisplayName("a key naming no feature is reported, so a typo is not a silent no-op")
    void unknownKeys() {
        AiFeatureSwitches switches = new AiFeatureSwitches(Map.of("order-intak", new AiFeatureSwitches.Toggle(false),
                "ask-tms", new AiFeatureSwitches.Toggle(false)));

        assertThat(switches.unknownKeys(AiFeatures.ALL)).containsExactly("orderintak");
    }

    @Test
    @DisplayName("every model feature has a code in AiFeatures.ALL, each a valid metering code")
    void catalogue() {
        assertThat(AiFeatures.ALL).hasSize(9).doesNotHaveDuplicates().allMatch(AiFeatures::isValid);
    }
}
