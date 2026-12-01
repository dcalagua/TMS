package com.ebim.tms.intelligence.application.copilot;

import com.ebim.tms.fleet.application.FleetDocumentFilter;
import com.ebim.tms.fleet.application.FleetDocumentService;
import com.ebim.tms.fleet.application.FleetDocumentView;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskFactorText;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskService;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskViews;
import com.ebim.tms.intelligence.application.delayrisk.RiskBand;
import com.ebim.tms.planning.application.ControlTowerFilter;
import com.ebim.tms.planning.application.CachedMonitoringReads;
import com.ebim.tms.planning.application.ControlTowerView;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.reference.FleetDocumentStatus;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Gathers the briefing's facts from the modules that own them, through their application services
 * - the same reads their own screens make, with the same company scoping and RLS. Nothing is
 * queried here directly.
 *
 * <p>Each family is read only when the caller holds that family's own read permission: the copilot
 * permission adds words to facts, it never widens what a person may see.
 *
 * <p>A family that fails to load is skipped and logged, not fatal: a briefing without the document
 * expiries is still a briefing.
 */
@Component
public class CopilotFactCollector {

    private static final Logger log = LoggerFactory.getLogger(CopilotFactCollector.class);

    private final CachedMonitoringReads controlTower;
    private final FleetDocumentService fleetDocumentService;
    private final DelayRiskService delayRiskService;

    public CopilotFactCollector(CachedMonitoringReads controlTower, FleetDocumentService fleetDocumentService,
            DelayRiskService delayRiskService) {
        this.controlTower = controlTower;
        this.fleetDocumentService = fleetDocumentService;
        this.delayRiskService = delayRiskService;
    }

    public CopilotFacts collect(CompanyScope scope, LocalDate date) {
        ControlTowerView tower = null;
        if (scope.has(Permission.MONITORING_TRANSPORT_READ)) {
            try {
                // The same few-seconds-old overview the screen beside the briefing shows (workstream E2).
                tower = controlTower.overview(scope, new ControlTowerFilter(date, null, null, null));
            } catch (RuntimeException failed) {
                log.warn("Copilot could not read the control tower: {}", failed.getClass().getSimpleName());
            }
        }
        LocalDate day = tower != null ? tower.date() : date != null ? date : scope.today();
        OffsetDateTime now = tower != null ? tower.generatedAt() : OffsetDateTime.now(scope.zoneId());

        PageResponse<FleetDocumentView> expired = null;
        PageResponse<FleetDocumentView> expiring = null;
        if (scope.has(Permission.FLEET_DOCUMENT_READ)) {
            try {
                expired = documents(scope, FleetDocumentStatus.EXPIRED);
                expiring = documents(scope, FleetDocumentStatus.EXPIRING_SOON);
            } catch (RuntimeException failed) {
                log.warn("Copilot could not read fleet documents: {}", failed.getClass().getSimpleName());
            }
        }
        // ADR-036: the predicted delay risk reads the same trips the tower does, so the same permission.
        List<CopilotFacts.PredictedRisk> predicted = List.of();
        if (scope.has(Permission.MONITORING_TRANSPORT_READ)) {
            try {
                predicted = predictions(delayRiskService.trips(scope, day));
            } catch (RuntimeException failed) {
                log.warn("Copilot could not read the delay risk: {}", failed.getClass().getSimpleName());
            }
        }
        return new CopilotFacts(day, now, tower,
                facts(expired), expired == null ? 0 : expired.totalElements(),
                facts(expiring), expiring == null ? 0 : expiring.totalElements(), predicted);
    }

    /** The MEDIUM and HIGH stops, riskiest first, minimised to a reference and the reasons' numbers. */
    static List<CopilotFacts.PredictedRisk> predictions(DelayRiskViews.TripsView view) {
        List<CopilotFacts.PredictedRisk> risks = new ArrayList<>();
        for (DelayRiskViews.TripRisk trip : view.trips()) {
            for (DelayRiskViews.StopRisk stop : trip.stops()) {
                if (stop.probability() == null || stop.band() == null || stop.band() == RiskBand.LOW) {
                    continue;
                }
                StringBuilder reference = new StringBuilder(trip.shipmentNumber() == null ? "?" : trip.shipmentNumber());
                reference.append(" #").append(stop.sequence());
                if (stop.destinationCode() != null) {
                    reference.append(' ').append(stop.destinationCode());
                }
                risks.add(new CopilotFacts.PredictedRisk(trip.tripId(), stop.stopId(), reference.toString(),
                        Math.round(stop.probability() * 100), stop.band().name(),
                        stop.provenance() == null ? null : stop.provenance().name(), stop.expectedDelayMinutes(),
                        stop.factors().stream().map(DelayRiskFactorText::forModel).toList()));
            }
        }
        risks.sort(Comparator.comparingLong(CopilotFacts.PredictedRisk::probabilityPercent).reversed()
                .thenComparing(CopilotFacts.PredictedRisk::reference));
        return risks;
    }

    private PageResponse<FleetDocumentView> documents(CompanyScope scope, FleetDocumentStatus status) {
        // The documents screen's default order is soonest expiry first: for EXPIRED that is the
        // longest overdue, for EXPIRING_SOON the next to lapse - the worst first, either way.
        return fleetDocumentService.list(scope, new FleetDocumentFilter(null, null, null, null, status, true),
                new PageQuery(0, CopilotRules.MAX_ITEMS, null));
    }

    private static List<CopilotFacts.DocumentFact> facts(PageResponse<FleetDocumentView> page) {
        if (page == null) {
            return List.of();
        }
        return page.content().stream()
                .map(document -> new CopilotFacts.DocumentFact(
                        document.subjectType() == null ? null : document.subjectType().name(),
                        document.subjectCode(),
                        document.documentType() == null ? null : document.documentType().name(),
                        document.daysToExpiry(), document.mandatory()))
                .toList();
    }
}
