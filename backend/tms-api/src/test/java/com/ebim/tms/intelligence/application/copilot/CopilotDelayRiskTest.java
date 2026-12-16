package com.ebim.tms.intelligence.application.copilot;

import static com.ebim.tms.intelligence.application.copilot.CopilotFixtures.DAY;
import static com.ebim.tms.intelligence.application.copilot.CopilotFixtures.NOW;
import static com.ebim.tms.intelligence.application.copilot.CopilotFixtures.quietSummary;
import static com.ebim.tms.intelligence.application.copilot.CopilotFixtures.tower;
import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.intelligence.application.delayrisk.DelayRiskPredictor.Factor;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskViews;
import com.ebim.tms.intelligence.domain.copilot.Finding;
import com.ebim.tms.intelligence.domain.copilot.FindingCode;
import com.ebim.tms.intelligence.domain.copilot.FindingItem;
import com.ebim.tms.intelligence.domain.copilot.FindingSeverity;
import com.ebim.tms.intelligence.domain.delayrisk.DelayRiskFeature;
import com.ebim.tms.intelligence.domain.delayrisk.RiskBand;
import com.ebim.tms.intelligence.domain.delayrisk.RiskProvenance;
import com.ebim.tms.planning.application.ControlTowerAdvisoryView;
import com.ebim.tms.planning.application.ControlTowerAdvisoryView.AdvisoryType;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * ADR-036 inside the copilot: predicted delay risk augments the deterministic DELAY_RISK rule - the
 * predictions come first with their reasons, the rule's advisories still appear for any stop the
 * prediction did not cover, and the narrating model receives the reasons without names.
 */
class CopilotDelayRiskTest {

    private static final UUID TRIP = UUID.randomUUID();
    private static final UUID STOP_A = UUID.randomUUID();
    private static final UUID STOP_B = UUID.randomUUID();

    private static CopilotFacts.PredictedRisk risk(UUID stopId, String reference, long percent, String band) {
        return new CopilotFacts.PredictedRisk(TRIP, stopId, reference, percent, band, "HISTORY", 12L,
                List.of("CARRIER_ZONE: the trip's carrier in this zone (late in 40% of 25 past stops)"));
    }

    private static CopilotFacts facts(List<ControlTowerAdvisoryView> advisories, List<CopilotFacts.PredictedRisk> risks) {
        return new CopilotFacts(DAY, NOW, tower(quietSummary(), List.of(), List.of(), List.of(), advisories), List.of(),
                0, List.of(), 0, risks);
    }

    @Test
    @DisplayName("predictions lead the finding with their probability and reasons; uncovered rule advisories follow")
    void predictionsAugmentTheRule() {
        ControlTowerAdvisoryView covered = new ControlTowerAdvisoryView(AdvisoryType.STOP_ETA_MISSES_WINDOW, TRIP,
                "SH-1", STOP_A, null, null, "eta misses window");
        ControlTowerAdvisoryView uncovered = new ControlTowerAdvisoryView(AdvisoryType.STOP_ETA_MISSES_WINDOW,
                UUID.randomUUID(), "SH-9", UUID.randomUUID(), null, null, "eta misses window");

        List<Finding> findings = CopilotRules.evaluate(facts(List.of(covered, uncovered),
                List.of(risk(STOP_A, "SH-1 #1 CLI-1", 72, "HIGH"), risk(STOP_B, "SH-1 #2 CLI-2", 41, "MEDIUM"))));

        assertThat(findings).singleElement().satisfies(finding -> {
            assertThat(finding.code()).isEqualTo(FindingCode.DELAY_RISK);
            assertThat(finding.severity()).isEqualTo(FindingSeverity.HIGH);
            assertThat(finding.count()).isEqualTo(3);
            assertThat(finding.link()).isEqualTo("/trips/" + TRIP);
            assertThat(finding.items()).extracting(FindingItem::reference)
                    .containsExactly("SH-1 #1 CLI-1", "SH-1 #2 CLI-2", "SH-9");
            assertThat(finding.items()).extracting(FindingItem::kind)
                    .containsExactly("PREDICTED_HISTORY", "PREDICTED_HISTORY", "STOP_ETA_MISSES_WINDOW");
            assertThat(finding.items().get(0).metric()).isEqualTo(72);
            assertThat(finding.items().get(0).factors()).hasSize(1);
            assertThat(finding.items().get(2).factors()).isEmpty();
        });
    }

    @Test
    @DisplayName("only MEDIUM predictions make a MEDIUM finding")
    void mediumOnly() {
        List<Finding> findings = CopilotRules.evaluate(facts(List.of(), List.of(risk(STOP_B, "SH-2 #1", 35, "MEDIUM"))));
        assertThat(findings).singleElement().satisfies(finding -> {
            assertThat(finding.code()).isEqualTo(FindingCode.DELAY_RISK);
            assertThat(finding.severity()).isEqualTo(FindingSeverity.MEDIUM);
        });
    }

    @Test
    @DisplayName("the collector keeps MEDIUM and HIGH stops, riskiest first, as references without names")
    void collectorMinimisesPredictions() {
        Factor factor = new Factor(DelayRiskFeature.CARRIER_ZONE, "c|Z:z", "Zona Norte", "Transportes Lentos", 0.4,
                25, 0.8, null, null);
        DelayRiskViews.StopRisk low = stop(UUID.randomUUID(), 1, 0.1, RiskBand.LOW, List.of());
        DelayRiskViews.StopRisk high = stop(STOP_A, 2, 0.72, RiskBand.HIGH, List.of(factor));
        DelayRiskViews.StopRisk medium = stop(STOP_B, 3, 0.45, RiskBand.MEDIUM, List.of());
        DelayRiskViews.TripRisk trip = new DelayRiskViews.TripRisk(TRIP, "SH-1", "IN_TRANSIT", "Transportes Lentos",
                0.72, RiskBand.HIGH, 12L, RiskProvenance.HISTORY, 200, STOP_A, 2, "Bodega", List.of(factor), 10L, false,
                List.of(low, high, medium));
        DelayRiskViews.TripsView view = new DelayRiskViews.TripsView(DAY, NOW,
                new DelayRiskViews.ModelInfo(RiskProvenance.HISTORY, 200, 40, 0.2, NOW, DAY, DAY, 30), List.of(trip));

        List<CopilotFacts.PredictedRisk> risks = CopilotFactCollector.predictions(view);

        assertThat(risks).extracting(CopilotFacts.PredictedRisk::reference).containsExactly("SH-1 #2 CLI-2", "SH-1 #3 CLI-3");
        assertThat(risks.get(0).probabilityPercent()).isEqualTo(72);
        assertThat(risks.get(0).factors()).singleElement().satisfies(line -> {
            assertThat(line).startsWith("CARRIER_ZONE:").contains("40%").contains("25");
            assertThat(line).doesNotContain("Zona Norte").doesNotContain("Transportes");
        });
    }

    @Test
    @DisplayName("the narrator sends the factors of a predicted stop and its unit")
    void narratorSendsFactors() {
        BriefingNarrator narrator = new BriefingNarrator(JsonMapper.builder().build());
        List<Finding> findings = CopilotRules.evaluate(facts(List.of(), List.of(risk(STOP_A, "SH-1 #1 CLI-1", 72, "HIGH"))));

        String content = narrator.userContent(DAY, findings);

        assertThat(content).contains("\"factors\":[\"CARRIER_ZONE: the trip's carrier in this zone (late in 40% of 25 past stops)\"]");
        assertThat(content).contains("predicted probability (%) of arriving after the window closes");
    }

    private static DelayRiskViews.StopRisk stop(UUID id, int sequence, double probability, RiskBand band,
            List<Factor> factors) {
        return new DelayRiskViews.StopRisk(id, sequence, UUID.randomUUID(), "CLI-" + sequence, "Bodega " + sequence,
                "PENDING", LocalTime.of(8, 0), LocalTime.of(12, 0), NOW, NOW, probability, band, 5L,
                RiskProvenance.HISTORY, 200, factors);
    }
}
