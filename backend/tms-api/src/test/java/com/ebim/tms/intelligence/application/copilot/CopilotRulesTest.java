package com.ebim.tms.intelligence.application.copilot;

import static com.ebim.tms.intelligence.application.copilot.CopilotFixtures.advisory;
import static com.ebim.tms.intelligence.application.copilot.CopilotFixtures.blocker;
import static com.ebim.tms.intelligence.application.copilot.CopilotFixtures.exception;
import static com.ebim.tms.intelligence.application.copilot.CopilotFixtures.facts;
import static com.ebim.tms.intelligence.application.copilot.CopilotFixtures.quietSummary;
import static com.ebim.tms.intelligence.application.copilot.CopilotFixtures.stop;
import static com.ebim.tms.intelligence.application.copilot.CopilotFixtures.summary;
import static com.ebim.tms.intelligence.application.copilot.CopilotFixtures.tower;
import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.intelligence.domain.copilot.Finding;
import com.ebim.tms.intelligence.domain.copilot.FindingCode;
import com.ebim.tms.intelligence.domain.copilot.FindingItem;
import com.ebim.tms.intelligence.domain.copilot.FindingSeverity;
import com.ebim.tms.planning.application.ControlTowerAdvisoryView.AdvisoryType;
import com.ebim.tms.planning.application.ControlTowerBlockerView.BlockerReason;
import com.ebim.tms.planning.domain.TripExceptionType;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CopilotRulesTest {

    @Test
    @DisplayName("a quiet day has no findings")
    void quietDay() {
        assertThat(CopilotRules.evaluate(CopilotFixtures.quiet())).isEmpty();
    }

    @Test
    @DisplayName("no tower facts (caller cannot read the tower) means no tower findings, not guesses")
    void noTowerNoFindings() {
        assertThat(CopilotRules.evaluate(new CopilotFacts(CopilotFixtures.DAY, CopilotFixtures.NOW, null,
                List.of(), 0, List.of(), 0))).isEmpty();
    }

    @Test
    @DisplayName("a stop an hour past its window is critical, worst first, and items are capped")
    void stopsPastWindow() {
        var stops = IntStream.rangeClosed(1, 7).mapToObj(i -> stop("SH-00000" + i, i, (long) i * 10)).toList();
        var lateOnly = new java.util.ArrayList<>(stops);
        lateOnly.add(stop("SH-000099", 9, null));
        lateOnly.add(stop("SH-000100", 10, 75L));

        List<Finding> findings = CopilotRules.evaluate(facts(tower(quietSummary(), List.of(), lateOnly, List.of(),
                List.of())));

        assertThat(findings).hasSize(1);
        Finding late = findings.get(0);
        assertThat(late.code()).isEqualTo(FindingCode.STOPS_PAST_WINDOW);
        assertThat(late.severity()).isEqualTo(FindingSeverity.CRITICAL);
        assertThat(late.count()).isEqualTo(8);
        assertThat(late.items()).hasSize(CopilotRules.MAX_ITEMS);
        assertThat(late.items().get(0).metric()).isEqualTo(75L);
        assertThat(late.items().get(0).reference()).isEqualTo("SH-000100 #10 CLI-10");
        assertThat(late.items().get(0).link()).startsWith("/trips/");
    }

    @Test
    @DisplayName("a stop under an hour late is HIGH, not critical")
    void slightlyLateIsHigh() {
        List<Finding> findings = CopilotRules.evaluate(facts(tower(quietSummary(), List.of(),
                List.of(stop("SH-1", 1, 15L)), List.of(), List.of())));
        assertThat(findings.get(0).severity()).isEqualTo(FindingSeverity.HIGH);
    }

    @Test
    @DisplayName("the ETA advisory becomes the 'riesgo de retraso' finding")
    void delayRisk() {
        List<Finding> findings = CopilotRules.evaluate(facts(tower(quietSummary(), List.of(), List.of(), List.of(),
                List.of(advisory(AdvisoryType.STOP_ETA_MISSES_WINDOW, "SH-7"),
                        advisory(AdvisoryType.STOP_ETA_MISSES_WINDOW, "SH-8")))));
        assertThat(findings).singleElement().satisfies(finding -> {
            assertThat(finding.code()).isEqualTo(FindingCode.DELAY_RISK);
            assertThat(finding.severity()).isEqualTo(FindingSeverity.HIGH);
            assertThat(finding.count()).isEqualTo(2);
            assertThat(finding.items()).extracting(FindingItem::reference).containsExactly("SH-7", "SH-8");
        });
    }

    @Test
    @DisplayName("a breakdown makes the incidents finding critical")
    void breakdownIsCritical() {
        List<Finding> findings = CopilotRules.evaluate(facts(tower(quietSummary(),
                List.of(exception("SH-1", TripExceptionType.TRAFFIC_DELAY),
                        exception("SH-2", TripExceptionType.VEHICLE_BREAKDOWN)),
                List.of(), List.of(), List.of())));
        assertThat(findings).singleElement().satisfies(finding -> {
            assertThat(finding.code()).isEqualTo(FindingCode.OPEN_EXCEPTIONS);
            assertThat(finding.severity()).isEqualTo(FindingSeverity.CRITICAL);
            assertThat(finding.link()).isEqualTo("/incidents");
            assertThat(finding.items()).extracting(FindingItem::kind)
                    .containsExactlyInAnyOrder("TRAFFIC_DELAY", "VEHICLE_BREAKDOWN");
        });
    }

    @Test
    @DisplayName("findings are ranked by severity, then by size")
    void ranking() {
        var tower = tower(summary(2, 1, 40L, 3),
                List.of(exception("SH-1", TripExceptionType.TRAFFIC_DELAY)),
                List.of(stop("SH-2", 1, 90L)),
                List.of(blocker("SH-3", BlockerReason.DRIVER_UNAVAILABLE)),
                List.of(advisory(AdvisoryType.SETTLEMENT_DISCREPANCY_OPEN, "SH-4"),
                        advisory(AdvisoryType.AWAITING_WAREHOUSE_DISPATCH, "SH-5")));

        List<Finding> findings = CopilotRules.evaluate(facts(tower));

        assertThat(findings).extracting(Finding::code).containsExactly(
                FindingCode.STOPS_PAST_WINDOW,       // CRITICAL
                FindingCode.TRIPS_OVERDUE,           // HIGH x2
                FindingCode.OPEN_EXCEPTIONS,         // HIGH x1
                FindingCode.DISPATCH_BLOCKED,        // HIGH x1
                FindingCode.UNPLANNED_ORDERS,        // MEDIUM x40
                FindingCode.TRIPS_DEPARTED_LATE,     // MEDIUM x1
                FindingCode.AWAITING_DISPATCH_CONFIRMATION,
                FindingCode.SETTLEMENT_DISCREPANCIES,
                FindingCode.DRAFT_TRIPS);            // LOW
        assertThat(findings).isSortedAccordingTo(
                java.util.Comparator.comparingLong(Finding::score).reversed());
    }

    @Test
    @DisplayName("a settlement discrepancy links to the settlement screen with the discrepancy id")
    void discrepancyLink() {
        var item = CopilotRules.evaluate(facts(tower(quietSummary(), List.of(), List.of(), List.of(),
                List.of(advisory(AdvisoryType.SETTLEMENT_DISCREPANCY_OPEN, "SH-4"))))).get(0).items().get(0);
        assertThat(item.link()).startsWith("/settlement?discrepancy=");
        assertThat(item.amount()).isEqualByComparingTo("150.00");
        assertThat(item.currency()).isEqualTo("PEN");
    }

    @Test
    @DisplayName("expired mandatory documents are HIGH; expiring ones LOW")
    void documents() {
        var expired = List.of(new CopilotFacts.DocumentFact("DRIVER", "DRV-01", "DRIVER_LICENSE", -3L, true));
        var expiring = List.of(new CopilotFacts.DocumentFact("VEHICLE", "VH-02", "SOAT", 5L, true));
        List<Finding> findings = CopilotRules.evaluate(new CopilotFacts(CopilotFixtures.DAY, CopilotFixtures.NOW,
                null, expired, 4, expiring, 1));
        assertThat(findings).extracting(Finding::code, Finding::severity, Finding::count).containsExactly(
                org.assertj.core.groups.Tuple.tuple(FindingCode.FLEET_DOCUMENTS_EXPIRED, FindingSeverity.HIGH, 4L),
                org.assertj.core.groups.Tuple.tuple(FindingCode.FLEET_DOCUMENTS_EXPIRING, FindingSeverity.LOW, 1L));
    }

    @Test
    @DisplayName("no item carries a destination name, a plate or an incident note")
    void itemsAreMinimised() {
        var tower = tower(quietSummary(), List.of(exception("SH-1", TripExceptionType.OTHER)),
                List.of(stop("SH-2", 1, 30L)), List.of(), List.of(advisory(AdvisoryType.STOP_ETA_MISSES_WINDOW, "SH-3")));
        String rendered = CopilotRules.evaluate(facts(tower)).toString();
        assertThat(rendered).doesNotContain("Bodega Cliente", "ABC-123", "Juan", "999-888-777");
    }
}
