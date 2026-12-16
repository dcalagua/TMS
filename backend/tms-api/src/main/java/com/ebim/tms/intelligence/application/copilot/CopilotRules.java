package com.ebim.tms.intelligence.application.copilot;

import com.ebim.tms.intelligence.domain.copilot.Finding;
import com.ebim.tms.intelligence.domain.copilot.FindingCode;
import com.ebim.tms.intelligence.domain.copilot.FindingItem;
import com.ebim.tms.intelligence.domain.copilot.FindingSeverity;
import com.ebim.tms.planning.application.ControlTowerAdvisoryView;
import com.ebim.tms.planning.application.ControlTowerAdvisoryView.AdvisoryType;
import com.ebim.tms.planning.application.ControlTowerBlockerView;
import com.ebim.tms.planning.application.ControlTowerExceptionView;
import com.ebim.tms.planning.application.ControlTowerStopView;
import com.ebim.tms.planning.application.ControlTowerSummaryView;
import com.ebim.tms.planning.application.ControlTowerView;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The copilot's judgement, and the only place it lives: pure functions from {@link CopilotFacts}
 * to ranked {@link Finding}s. No I/O, no clock, no model - the same facts always give the same
 * findings, which is what lets a person trust the panel with AI switched off and what lets the
 * narration be cached by situation.
 *
 * <p>Severity is decided here and nowhere else. The model is told the severity; it is never asked.
 */
public final class CopilotRules {

    /** Items kept per finding. The count stays exact; the list is the worst few. */
    static final int MAX_ITEMS = 5;

    /** A stop this far past its window is a customer already on the phone. */
    static final long CRITICAL_MINUTES_PAST_WINDOW = 60;

    private static final Set<AdvisoryType> DISPATCH_ADVISORIES = EnumSet.of(
            AdvisoryType.AWAITING_WAREHOUSE_DISPATCH, AdvisoryType.EXTERNAL_DISPATCH_UNMATCHED,
            AdvisoryType.DISPATCH_MISMATCH);

    private CopilotRules() {
    }

    /** Every finding the facts support, highest score first. Empty means "nothing needs you". */
    public static List<Finding> evaluate(CopilotFacts facts) {
        List<Finding> findings = new ArrayList<>();
        ControlTowerView tower = facts.tower();
        delayRisk(facts).ifPresent(findings::add);
        if (tower != null) {
            stopsPastWindow(tower).ifPresent(findings::add);
            openExceptions(tower).ifPresent(findings::add);
            blockers(tower).ifPresent(findings::add);
            summaryCounts(tower.summary(), findings);
            dispatchAdvisories(tower).ifPresent(findings::add);
            advisories(tower, AdvisoryType.ORDER_HOLD_ON_COMMITTED_TRIP, FindingCode.ORDER_HOLD_ON_COMMITTED_TRIP,
                    FindingSeverity.MEDIUM).ifPresent(findings::add);
            advisories(tower, AdvisoryType.SETTLEMENT_DISCREPANCY_OPEN, FindingCode.SETTLEMENT_DISCREPANCIES,
                    FindingSeverity.MEDIUM).ifPresent(findings::add);
        }
        documents(facts).forEach(findings::add);
        findings.sort(Comparator.comparingLong(Finding::score).reversed()
                .thenComparing(finding -> finding.code().ordinal()));
        return List.copyOf(findings);
    }

    private static java.util.Optional<Finding> stopsPastWindow(ControlTowerView tower) {
        List<ControlTowerStopView> late = tower.outstandingStops().stream()
                .filter(stop -> stop.minutesPastWindow() != null && stop.minutesPastWindow() > 0)
                .sorted(Comparator.comparing(ControlTowerStopView::minutesPastWindow).reversed())
                .toList();
        if (late.isEmpty()) {
            return java.util.Optional.empty();
        }
        boolean critical = late.get(0).minutesPastWindow() >= CRITICAL_MINUTES_PAST_WINDOW;
        List<FindingItem> items = late.stream().limit(MAX_ITEMS)
                .map(stop -> new FindingItem(stopReference(stop), null, stop.minutesPastWindow(), null, null,
                        tripLink(stop.tripId())))
                .toList();
        return java.util.Optional.of(new Finding(FindingCode.STOPS_PAST_WINDOW,
                critical ? FindingSeverity.CRITICAL : FindingSeverity.HIGH, late.size(),
                tripLink(late.get(0).tripId()), items));
    }

    /**
     * DELAY_RISK (ADR-036): the stops the delay model predicts at MEDIUM or HIGH risk, riskiest first,
     * each with its reasons; then the tower's {@code STOP_ETA_MISSES_WINDOW} advisories for any stop the
     * prediction did not already cover - so the deterministic rule is augmented, never lost. HIGH when
     * a stop is HIGH or the rule fires; MEDIUM when only MEDIUM predictions remain.
     */
    static java.util.Optional<Finding> delayRisk(CopilotFacts facts) {
        List<CopilotFacts.PredictedRisk> predicted = facts.predictedRisks();
        Set<java.util.UUID> covered = new java.util.HashSet<>();
        List<FindingItem> items = new ArrayList<>();
        boolean high = false;
        for (CopilotFacts.PredictedRisk risk : predicted) {
            covered.add(risk.stopId());
            high |= "HIGH".equals(risk.band());
            items.add(new FindingItem(risk.reference(), "PREDICTED_" + risk.provenance(), risk.probabilityPercent(),
                    null, null, tripLink(risk.tripId()), risk.factors()));
        }
        List<ControlTowerAdvisoryView> ruleOnly = facts.tower() == null ? List.of() : facts.tower().advisories()
                .stream()
                .filter(advisory -> advisory.type() == AdvisoryType.STOP_ETA_MISSES_WINDOW)
                .filter(advisory -> advisory.sourceId() == null || !covered.contains(advisory.sourceId()))
                .toList();
        if (items.isEmpty() && ruleOnly.isEmpty()) {
            return java.util.Optional.empty();
        }
        high |= !ruleOnly.isEmpty();
        items.addAll(advisoryItems(ruleOnly));
        String link = items.get(0).link() == null ? "/control-tower" : items.get(0).link();
        return java.util.Optional.of(new Finding(FindingCode.DELAY_RISK,
                high ? FindingSeverity.HIGH : FindingSeverity.MEDIUM, items.size(), link,
                items.stream().limit(MAX_ITEMS).toList()));
    }

    private static java.util.Optional<Finding> openExceptions(ControlTowerView tower) {
        List<ControlTowerExceptionView> open = tower.openExceptions().stream()
                .sorted(Comparator.comparing(ControlTowerExceptionView::reportedAt,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        if (open.isEmpty()) {
            return java.util.Optional.empty();
        }
        boolean breakdown = open.stream().anyMatch(exception -> exception.exceptionType() != null
                && "VEHICLE_BREAKDOWN".equals(exception.exceptionType().name()));
        List<FindingItem> items = open.stream().limit(MAX_ITEMS)
                .map(exception -> new FindingItem(exception.shipmentNumber(),
                        exception.exceptionType() == null ? null : exception.exceptionType().name(), null, null, null,
                        tripLink(exception.tripId())))
                .toList();
        return java.util.Optional.of(new Finding(FindingCode.OPEN_EXCEPTIONS,
                breakdown ? FindingSeverity.CRITICAL : FindingSeverity.HIGH, open.size(), "/incidents", items));
    }

    private static java.util.Optional<Finding> blockers(ControlTowerView tower) {
        List<ControlTowerBlockerView> blockers = tower.blockers();
        if (blockers.isEmpty()) {
            return java.util.Optional.empty();
        }
        List<FindingItem> items = blockers.stream().limit(MAX_ITEMS)
                .map(blocker -> new FindingItem(blocker.shipmentNumber(),
                        blocker.reason() == null ? null : blocker.reason().name(), null, null, null,
                        tripLink(blocker.tripId())))
                .toList();
        return java.util.Optional.of(new Finding(FindingCode.DISPATCH_BLOCKED, FindingSeverity.HIGH, blockers.size(),
                tripLink(blockers.get(0).tripId()), items));
    }

    private static void summaryCounts(ControlTowerSummaryView summary, List<Finding> findings) {
        if (summary == null) {
            return;
        }
        if (summary.tripsOverdue() > 0) {
            findings.add(new Finding(FindingCode.TRIPS_OVERDUE, FindingSeverity.HIGH, summary.tripsOverdue(),
                    "/control-tower", List.of()));
        }
        if (summary.tripsDepartedLate() > 0) {
            findings.add(new Finding(FindingCode.TRIPS_DEPARTED_LATE, FindingSeverity.MEDIUM,
                    summary.tripsDepartedLate(), "/control-tower", List.of()));
        }
        if (summary.ordersUnplanned() != null && summary.ordersUnplanned() > 0) {
            findings.add(new Finding(FindingCode.UNPLANNED_ORDERS, FindingSeverity.MEDIUM, summary.ordersUnplanned(),
                    "/planning", List.of()));
        }
        if (summary.tripsDraft() > 0) {
            findings.add(new Finding(FindingCode.DRAFT_TRIPS, FindingSeverity.LOW, summary.tripsDraft(), "/trips",
                    List.of()));
        }
    }

    private static java.util.Optional<Finding> dispatchAdvisories(ControlTowerView tower) {
        List<ControlTowerAdvisoryView> matching = tower.advisories().stream()
                .filter(advisory -> DISPATCH_ADVISORIES.contains(advisory.type()))
                .toList();
        if (matching.isEmpty()) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(new Finding(FindingCode.AWAITING_DISPATCH_CONFIRMATION, FindingSeverity.MEDIUM,
                matching.size(), "/control-tower", advisoryItems(matching)));
    }

    private static java.util.Optional<Finding> advisories(ControlTowerView tower, AdvisoryType type, FindingCode code,
            FindingSeverity severity) {
        List<ControlTowerAdvisoryView> matching = tower.advisories().stream()
                .filter(advisory -> advisory.type() == type)
                .toList();
        if (matching.isEmpty()) {
            return java.util.Optional.empty();
        }
        String link = type == AdvisoryType.SETTLEMENT_DISCREPANCY_OPEN ? "/settlement"
                : advisoryLink(matching.get(0));
        return java.util.Optional.of(new Finding(code, severity, matching.size(), link, advisoryItems(matching)));
    }

    private static List<FindingItem> advisoryItems(List<ControlTowerAdvisoryView> advisories) {
        return advisories.stream().limit(MAX_ITEMS)
                .map(advisory -> new FindingItem(advisory.shipmentNumber(), advisory.type().name(), null,
                        advisory.amount(), advisory.currency(), advisoryLink(advisory)))
                .toList();
    }

    private static List<Finding> documents(CopilotFacts facts) {
        List<Finding> findings = new ArrayList<>();
        if (facts.expiredDocumentCount() > 0) {
            boolean mandatory = facts.expiredDocuments().stream().anyMatch(CopilotFacts.DocumentFact::mandatory);
            findings.add(new Finding(FindingCode.FLEET_DOCUMENTS_EXPIRED,
                    mandatory ? FindingSeverity.HIGH : FindingSeverity.MEDIUM, facts.expiredDocumentCount(),
                    "/fleet/documents", documentItems(facts.expiredDocuments())));
        }
        if (facts.expiringDocumentCount() > 0) {
            findings.add(new Finding(FindingCode.FLEET_DOCUMENTS_EXPIRING, FindingSeverity.LOW,
                    facts.expiringDocumentCount(), "/fleet/documents", documentItems(facts.expiringDocuments())));
        }
        return findings;
    }

    private static List<FindingItem> documentItems(List<CopilotFacts.DocumentFact> documents) {
        return documents.stream().limit(MAX_ITEMS)
                .map(document -> new FindingItem(document.subjectCode(), document.documentType(),
                        document.daysToExpiry(), null, null, "/fleet/documents"))
                .toList();
    }

    private static String stopReference(ControlTowerStopView stop) {
        StringBuilder reference = new StringBuilder(stop.shipmentNumber() == null ? "?" : stop.shipmentNumber());
        reference.append(" #").append(stop.sequence());
        if (stop.destinationCode() != null) {
            reference.append(' ').append(stop.destinationCode());
        }
        return reference.toString();
    }

    private static String advisoryLink(ControlTowerAdvisoryView advisory) {
        if (advisory.type() == AdvisoryType.SETTLEMENT_DISCREPANCY_OPEN && advisory.sourceId() != null) {
            return "/settlement?discrepancy=" + advisory.sourceId();
        }
        return advisory.tripId() == null ? "/control-tower" : tripLink(advisory.tripId());
    }

    private static String tripLink(java.util.UUID tripId) {
        return tripId == null ? "/control-tower" : "/trips/" + tripId;
    }
}
