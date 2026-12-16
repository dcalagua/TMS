package com.ebim.tms.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ebim.tms.ai.application.port.StopSequenceModelPort;
import com.ebim.tms.ai.domain.StopSequencePrompt;
import com.ebim.tms.shared.api.FeatureNotConfiguredException;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort.StopSequenceAdvice;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort.StopSequenceQuestion;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The ADR-030 provider with the model replaced by a recording fake: no network, no SDK. */
class StopSequenceAdvisorServiceTest {

    private static final GeoPoint ORIGIN = GeoPoint.of(new BigDecimal("-12.046374"), new BigDecimal("-77.042793"));
    private static final GeoPoint STOP_1 = GeoPoint.of(new BigDecimal("-12.100000"), new BigDecimal("-77.000000"));
    private static final GeoPoint STOP_2 = GeoPoint.of(new BigDecimal("-12.200000"), new BigDecimal("-77.010000"));

    private static StopSequenceQuestion question() {
        return new StopSequenceQuestion(ORIGIN, List.of(STOP_1, STOP_2), List.of(
                List.of(BigDecimal.ZERO, BigDecimal.ONE, BigDecimal.TWO),
                List.of(BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ONE),
                List.of(BigDecimal.TWO, BigDecimal.ONE, BigDecimal.ZERO)));
    }

    /** Records what it was asked and answers a fixed advice. */
    private static final class FakeModel implements StopSequenceModelPort {
        private final boolean configured;
        private final List<String[]> calls = new ArrayList<>();

        FakeModel(boolean configured) {
            this.configured = configured;
        }

        @Override
        public boolean configured() {
            return configured;
        }

        @Override
        public StopSequenceAdvice propose(String systemPrompt, String userMessage) {
            calls.add(new String[] {systemPrompt, userMessage});
            return new StopSequenceAdvice(List.of(2, 1), "Primero la parada 2.", "fake-model", 120, 30);
        }
    }

    @Test
    @DisplayName("without a key the provider is unavailable and never reaches the model")
    void unconfiguredRefuses() {
        FakeModel model = new FakeModel(false);
        StopSequenceAdvisorService service = new StopSequenceAdvisorService(model);

        // The provider never looks at the company (the metering decorator does), so no scope is needed.
        assertThatThrownBy(() -> service.requireAvailable(null)).isInstanceOf(FeatureNotConfiguredException.class);
        assertThatThrownBy(() -> service.advise(null, question())).isInstanceOf(FeatureNotConfiguredException.class);
        assertThat(model.calls).isEmpty();
    }

    @Test
    @DisplayName("the model receives the fixed instructions and the geometry-only question, and its answer is returned whole")
    void asksTheModelWithTheDomainPrompt() {
        FakeModel model = new FakeModel(true);
        StopSequenceAdvisorService service = new StopSequenceAdvisorService(model);

        StopSequenceAdvice advice = service.advise(null, question());

        assertThat(model.calls).hasSize(1);
        assertThat(model.calls.get(0)[0]).isEqualTo(StopSequencePrompt.SYSTEM_PROMPT);
        assertThat(model.calls.get(0)[1]).isEqualTo(StopSequencePrompt.userMessage(question()));
        assertThat(advice.sequence()).containsExactly(2, 1);
        assertThat(advice.model()).isEqualTo("fake-model");
        assertThat(advice.inputTokens()).isEqualTo(120);
        assertThat(advice.outputTokens()).isEqualTo(30);
    }
}
