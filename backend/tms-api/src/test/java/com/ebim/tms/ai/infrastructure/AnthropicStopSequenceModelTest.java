package com.ebim.tms.ai.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The parts of the Anthropic adapter that need no network (ADR-030): what is configured, and that
 * an unconfigured deployment refuses before it builds a client.
 */
class AnthropicStopSequenceModelTest {

    @Test
    @DisplayName("without a key the adapter says so and refuses before building a client")
    void unconfiguredRefuses() {
        AnthropicStopSequenceModel model =
                new AnthropicStopSequenceModel(new AnthropicProperties("  ", null, null, null, null, null));

        assertThat(model.configured()).isFalse();
        assertThatThrownBy(() -> model.propose("system", "user")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("the properties default to the current Opus at medium effort and never print the key")
    void propertiesDefaultsAndRedaction() {
        AnthropicProperties properties = new AnthropicProperties("sk-ant-not-a-real-key", null, "HIGH", null, null, null);

        assertThat(properties.configured()).isTrue();
        assertThat(new AnthropicStopSequenceModel(properties).configured()).isTrue();
        assertThat(properties.model()).isEqualTo("claude-opus-5-5");
        assertThat(properties.effort()).isEqualTo("high");
        assertThat(properties.toString()).doesNotContain("sk-ant").contains("apiKey=<set>");
        assertThat(new AnthropicProperties(null, null, null, null, null, null).effort()).isEqualTo("medium");
    }

    @Test
    @DisplayName("an effort the API does not know is a startup error, not a 400 on the first click")
    void unknownEffortFailsFast() {
        assertThatThrownBy(() -> new AnthropicProperties("key", null, "extreme", null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("effort");
    }
}
