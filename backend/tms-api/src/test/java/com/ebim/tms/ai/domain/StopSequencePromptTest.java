package com.ebim.tms.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort.StopSequenceQuestion;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What «Optimizar paradas» sends a model (ADR-030 section 3): geometry and nothing else. */
class StopSequencePromptTest {

    static final GeoPoint ORIGIN = GeoPoint.of(new BigDecimal("-12.046374"), new BigDecimal("-77.042793"));
    static final GeoPoint STOP_1 = GeoPoint.of(new BigDecimal("-12.100000"), new BigDecimal("-77.000000"));
    static final GeoPoint STOP_2 = GeoPoint.of(new BigDecimal("-12.200000"), new BigDecimal("-77.010000"));

    static StopSequenceQuestion question() {
        List<List<BigDecimal>> matrix = List.of(
                List.of(new BigDecimal("0"), new BigDecimal("7.456"), new BigDecimal("18.1")),
                List.of(new BigDecimal("7.5"), new BigDecimal("0"), new BigDecimal("11.2")),
                Arrays.asList(new BigDecimal("18.0"), null, new BigDecimal("0")));
        return new StopSequenceQuestion(ORIGIN, List.of(STOP_1, STOP_2), matrix);
    }

    @Test
    @DisplayName("the message carries the stops by number, their coordinates and the matrix - and nothing else")
    void messageIsGeometryOnly() {
        String message = StopSequencePrompt.userMessage(question());

        assertThat(message)
                .contains("\"origin\":{\"lat\":-12.046374,\"lng\":-77.042793}")
                .contains("{\"number\":1,\"lat\":-12.100000,\"lng\":-77.000000}")
                .contains("{\"number\":2,\"lat\":-12.200000,\"lng\":-77.010000}")
                .contains("\"currentOrder\":[1,2]")
                // Two decimals, and an unmeasured leg is an explicit null rather than a guess.
                .contains("\"distanceKm\":[[0.00,7.46,18.10],[7.50,0.00,11.20],[18.00,null,0.00]]");
        // The JSON is all digits, signs, punctuation and the six key names.
        String json = message.substring(message.indexOf('{'));
        assertThat(json.replaceAll("\"(origin|stops|number|lat|lng|currentOrder|distanceKm)\"", "")
                .replace("null", "")).matches("[\\d\\-.,:\\[\\]{}]*");
    }

    @Test
    @DisplayName("the matrix must be square over the origin and every stop")
    void matrixShapeIsChecked() {
        assertThatThrownBy(() -> new StopSequenceQuestion(ORIGIN, List.of(STOP_1, STOP_2),
                List.of(List.of(BigDecimal.ZERO, BigDecimal.ONE), List.of(BigDecimal.ONE, BigDecimal.ZERO))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("the instructions are one fixed text, so prompt caching can work")
    void systemPromptIsFixed() {
        assertThat(StopSequencePrompt.SYSTEM_PROMPT)
                .contains("\"distanceKm\"")
                .contains("\"sequence\"")
                .contains("\"rationale\"")
                .doesNotContain("%s")
                .doesNotContain("{{");
    }
}
