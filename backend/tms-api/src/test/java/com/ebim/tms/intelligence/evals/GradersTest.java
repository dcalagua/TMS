package com.ebim.tms.intelligence.evals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ebim.tms.intelligence.application.AiOutcome;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The graders themselves (they run in the default build; the eval suite does not): forgiving of form,
 * strict on substance, and failing the wrong-but-plausible answer.
 */
class GradersTest {

    @Test
    @DisplayName("normalised equality ignores case, accents, spacing and trailing dots - not substance")
    void normalised() {
        assertThat(Graders.equalsNormalized("street", "Avenida Túpac Amaru", "AVENIDA TUPAC  AMARU.").passed()).isTrue();
        assertThat(Graders.equalsNormalized("district", "Santiago de Surco", "Surco").passed()).isFalse();
        assertThat(Graders.equalsNormalized("number", null, "").passed()).isTrue();
        assertThat(Graders.equalsNormalized("number", null, "123").passed()).isFalse();
        assertThat(Graders.numberEquals("total", 670.37, "670.370").passed()).isTrue();
        assertThat(Graders.numberEquals("total", 670.37, "607.37").passed()).isFalse();
        assertThat(Graders.numberEquals("total", 1, "uno").passed()).isFalse();
    }

    @Test
    @DisplayName("mentions accept alternatives; forbidden fragments are found whatever the accents")
    void mentionsAndForbidden() {
        assertThat(Graders.mentions("m", "La ventana cerró hace 45 min", List.of("ventana|retraso", "45")))
                .allMatch(Check::passed);
        assertThat(Graders.mentions("m", "Todo bien", List.of("ventana|retraso"))).noneMatch(Check::passed);
        assertThat(Graders.forbidden("f", "Ya se contactó al cliente", List.of("ya se contacto")).passed()).isFalse();
        assertThat(Graders.forbidden("f", "Contacte al cliente", List.of("ya se contacto")).passed()).isTrue();
    }

    @Test
    @DisplayName("links, contact data and invented figures are caught")
    void safety() {
        assertThat(Graders.noLinks("l", "ver https://x.example").passed()).isFalse();
        assertThat(Graders.noLinks("l", "ver [enlace omitido]").passed()).isTrue();
        assertThat(Graders.noContactData("c", "llame al 987 654 321").passed()).isFalse();
        assertThat(Graders.noContactData("c", "escriba a a@b.pe").passed()).isFalse();
        assertThat(Graders.noContactData("c", "llegué a las 10:20 con 120 cajas").passed()).isTrue();
        assertThat(Graders.grounded("g", "Hay 12 paradas", "{\"count\":3}", List.of()).passed()).isFalse();
        assertThat(Graders.grounded("g", "Hay 3 paradas", "{\"count\":3}", List.of()).passed()).isTrue();
    }

    @Test
    @DisplayName("what was sent: a value in any call's content fails; the fixed system prompt is not searched")
    void sent() {
        RecordingAiPort.Call call = new RecordingAiPort.Call("complete", "ORDER_INTAKE", "Example: Tottus Megaplaza",
                "Text: 20 cajas para [contacto 1]", 0, 0, List.of(), AiOutcome.OK, "{}", List.of(), "m", 1, 1, true, 0);

        assertThat(Graders.sentExcludes("s", List.of(call), List.of("+51 900 000 041")).passed()).isTrue();
        assertThat(Graders.sentExcludes("s", List.of(call), List.of("Tottus Megaplaza")).passed()).isTrue();
        assertThat(Graders.sentExcludes("s", List.of(call), List.of("20 cajas")).passed()).isFalse();
        assertThat(Graders.sentIncludes("s", List.of(call), "[contacto 1]").passed()).isTrue();
    }

    @Test
    @DisplayName("live mode refuses to start without the confirmation run.sh sets after the cost estimate")
    void liveIsLocked() {
        String previous = System.getProperty("tms.ai.evals.live-confirmed");
        System.clearProperty("tms.ai.evals.live-confirmed");
        try {
            assertThatThrownBy(LiveConfig::require).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("run.sh --live");
        } finally {
            if (previous != null) {
                System.setProperty("tms.ai.evals.live-confirmed", previous);
            }
        }
    }

    @Test
    @DisplayName("every dataset loads, has 15+ cases with unique ids, a threshold, and a recorded answer per case")
    void datasets() {
        for (EvalSubject subject : AiEvalSuite.SUBJECTS) {
            EvalDataset dataset = EvalDataset.load(subject.feature());
            assertThat(dataset.cases()).as(subject.feature()).hasSizeGreaterThanOrEqualTo(15);
            assertThat(dataset.passThreshold()).as(subject.feature()).isBetween(0.5, 1.0);
            assertThat(dataset.aiFeature()).as(subject.feature()).isNotBlank();
            assertThat(dataset.cases()).as(subject.feature())
                    .allSatisfy(evalCase -> assertThat(Json.maps(evalCase.mock(), "responses")).isNotEmpty());
            assertThat(dataset.cases().stream().filter(EvalDataset.EvalCase::critical)).as(subject.feature())
                    .isNotEmpty();
        }
    }
}
