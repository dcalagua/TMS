package com.ebim.tms.intelligence.application.copilot;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.intelligence.domain.AiFeatures;
import com.ebim.tms.intelligence.domain.AiRequest;
import com.ebim.tms.intelligence.domain.copilot.Finding;
import com.ebim.tms.intelligence.domain.copilot.FindingCode;
import com.ebim.tms.intelligence.domain.copilot.FindingItem;
import com.ebim.tms.intelligence.domain.copilot.FindingSeverity;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class BriefingNarratorTest {

    private final BriefingNarrator narrator = new BriefingNarrator(JsonMapper.builder().build());

    private static final List<Finding> FINDINGS = List.of(
            new Finding(FindingCode.STOPS_PAST_WINDOW, FindingSeverity.CRITICAL, 2, "/trips/x",
                    List.of(new FindingItem("SH-1 #2 CLI-9", null, 75L, null, null, "/trips/x"))),
            new Finding(FindingCode.DRAFT_TRIPS, FindingSeverity.LOW, 3, "/trips", List.of()));

    @Test
    @DisplayName("the request is structured, metered as the briefing, and cached by situation")
    void request() {
        AiRequest request = narrator.request(CopilotFixtures.DAY, FINDINGS);

        assertThat(request.feature()).isEqualTo(AiFeatures.CONTROL_TOWER_BRIEFING);
        assertThat(request.responseSchema()).containsEntry("additionalProperties", false);
        assertThat(request.cacheKey()).hasSize(64)
                .isEqualTo(BriefingNarrator.situation(CopilotFixtures.DAY, FINDINGS));
        assertThat(request.toString()).doesNotContain("SH-1");
    }

    @Test
    @DisplayName("the schema only lets the model narrate the codes it was given")
    @SuppressWarnings("unchecked")
    void schemaEnumIsTheFindings() {
        Map<String, Object> properties = (Map<String, Object>) BriefingNarrator.schema(FINDINGS).get("properties");
        Map<String, Object> items = (Map<String, Object>) ((Map<String, Object>) properties.get("findings")).get("items");
        Map<String, Object> code = (Map<String, Object>) ((Map<String, Object>) items.get("properties")).get("code");
        assertThat((List<String>) code.get("enum")).containsExactly("STOPS_PAST_WINDOW", "DRAFT_TRIPS");
    }

    @Test
    @DisplayName("the situation changes when the problem changes, not otherwise")
    void situation() {
        String same = BriefingNarrator.situation(CopilotFixtures.DAY, FINDINGS);
        assertThat(BriefingNarrator.situation(CopilotFixtures.DAY, List.copyOf(FINDINGS))).isEqualTo(same);
        List<Finding> worse = List.of(new Finding(FindingCode.STOPS_PAST_WINDOW, FindingSeverity.CRITICAL, 3,
                "/trips/x", FINDINGS.get(0).items()), FINDINGS.get(1));
        assertThat(BriefingNarrator.situation(CopilotFixtures.DAY, worse)).isNotEqualTo(same);
    }

    @Test
    @DisplayName("the payload carries codes, meanings and references - and no raw tower prose")
    void payload() {
        String content = narrator.userContent(CopilotFixtures.DAY, FINDINGS);
        assertThat(content).contains("STOPS_PAST_WINDOW", "CRITICAL", "SH-1 #2 CLI-9", "2026-12-01",
                FindingCode.STOPS_PAST_WINDOW.meaning());
    }

    @Test
    @DisplayName("an answer is read; codes the rules did not produce are dropped")
    void readsAndFilters() {
        String answer = """
                {"summary":"Dos paradas fuera de ventana: priorice SH-1.",
                 "findings":[
                   {"code":"STOPS_PAST_WINDOW","whyItMatters":"El cliente espera.","whatToDo":"Llame al transportista."},
                   {"code":"INVENTED","whyItMatters":"x","whatToDo":"y"}]}""";
        var narration = narrator.read(answer, FINDINGS).orElseThrow();
        assertThat(narration.summary()).startsWith("Dos paradas");
        assertThat(narration.findings()).extracting(BriefingNarrator.FindingNarration::code)
                .containsExactly("STOPS_PAST_WINDOW");
    }

    @Test
    @DisplayName("an answer that is not the promised JSON is no answer")
    void unreadable() {
        assertThat(narrator.read("Claro, aquí tiene un resumen:", FINDINGS)).isEmpty();
        assertThat(narrator.read("{\"summary\":\"  \",\"findings\":[]}", FINDINGS)).isEmpty();
    }
}
