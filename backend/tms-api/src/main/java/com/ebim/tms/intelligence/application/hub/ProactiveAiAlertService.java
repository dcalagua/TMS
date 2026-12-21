package com.ebim.tms.intelligence.application.hub;

import com.ebim.tms.intelligence.application.copilot.CopilotFactCollector;
import com.ebim.tms.intelligence.application.copilot.CopilotFacts;
import com.ebim.tms.intelligence.application.copilot.CopilotRules;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskService;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskViews;
import com.ebim.tms.intelligence.application.port.AiHubSettingsStore;
import com.ebim.tms.intelligence.domain.copilot.Finding;
import com.ebim.tms.intelligence.domain.copilot.FindingItem;
import com.ebim.tms.intelligence.domain.copilot.FindingSeverity;
import com.ebim.tms.intelligence.domain.delayrisk.RiskBand;
import com.ebim.tms.shared.notification.NotificationPublisher;
import com.ebim.tms.shared.notification.NotificationRequest;
import com.ebim.tms.shared.notification.NotificationType;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Proactive AI alerts (ADR-035 addendum "AI hub", V90): the two judgements the AI already makes on
 * every read, turned into a bell entry so nobody has to be looking at the right screen.
 *
 * <ul>
 *   <li>{@link NotificationType#AI_DELAY_RISK_HIGH} - the delay-risk model (ADR-036) rates a trip
 *       <em>on the road</em> ({@code IN_TRANSIT}) HIGH;</li>
 *   <li>{@link NotificationType#AI_CRITICAL_FINDING} - the copilot's rules (ADR-035 section 3) rate a
 *       finding on a trip CRITICAL.</li>
 * </ul>
 *
 * <p><b>Deterministic, and no model call.</b> Both judgements come from rules and statistics; no
 * token is spent and nothing leaves TMS. The company's AI switch is therefore not consulted - only
 * its own {@code ai_proactive_alerts} setting is.
 *
 * <p><b>One per trip, type and day.</b> The dedupe key is {@code TYPE:trip_id:date} (the company's
 * date), so a sweep every ten minutes rings once and a trip still at risk tomorrow rings again
 * tomorrow. {@code NotificationPublisher.raise} is idempotent on it (V32's unique index).
 *
 * <p><b>Never a customer.</b> The only write is {@code tms.notification} through
 * {@link NotificationPublisher}: an office bell. Nothing here reaches
 * {@code CustomerNotificationPublisher}, and a prediction moves no lifecycle (ADR-007, ADR-036 §8).
 *
 * <p><b>What it reads, and as whom.</b> Alerts are addressed to the company, and who is told is
 * decided per type when the bell is read ({@code NotificationType.visibleTo}). The sweep therefore
 * reads the transport monitor's facts with a scope holding exactly
 * {@code monitoring.transport:read} - whoever triggered it, a person or the job - and returns only
 * counts to its caller.
 */
@Service
public class ProactiveAiAlertService {

    private static final Logger log = LoggerFactory.getLogger(ProactiveAiAlertService.class);

    private static final Pattern TRIP_LINK = Pattern.compile("^/trips/([0-9a-fA-F-]{36})");
    static final String ON_THE_ROAD = "IN_TRANSIT";

    private final DelayRiskService delayRiskService;
    private final CopilotFactCollector factCollector;
    private final NotificationPublisher publisher;
    private final AiHubSettingsStore settingsStore;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public ProactiveAiAlertService(DelayRiskService delayRiskService, CopilotFactCollector factCollector,
            NotificationPublisher publisher, AiHubSettingsStore settingsStore,
            PlatformTransactionManager transactionManager, Clock clock) {
        this.delayRiskService = delayRiskService;
        this.factCollector = factCollector;
        this.publisher = publisher;
        this.settingsStore = settingsStore;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /**
     * @param enabled the company's {@code ai_proactive_alerts}; false = nothing was read or raised
     * @param delayRisks HIGH-risk trips on the road found (each raised at most once a day)
     * @param criticalFindings trips with a CRITICAL copilot finding found
     * @param raised alerts offered to the bell (the publisher drops the ones already there today)
     */
    @DeclaredNullability
    public record ScanResult(boolean enabled, int delayRisks, int criticalFindings, int raised,
            OffsetDateTime scannedAt) {
    }

    public ScanResult scan(CompanyScope scope) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (!settingsStore.load(scope.companyId()).proactiveAlerts()) {
            return new ScanResult(false, 0, 0, 0, now);
        }
        CompanyScope reader = alertReader(scope);
        LocalDate today = reader.today();
        List<NotificationRequest> alerts = new ArrayList<>();

        List<NotificationRequest> risks = List.of();
        try {
            risks = delayRiskAlerts(delayRiskService.trips(reader, today), today, now);
        } catch (RuntimeException failed) {
            log.warn("Proactive alerts could not read the delay risk of company {}: {}", scope.companyId(),
                    failed.getClass().getSimpleName());
        }
        alerts.addAll(risks);

        List<NotificationRequest> critical = List.of();
        try {
            CopilotFacts facts = factCollector.collect(reader, today);
            critical = criticalFindingAlerts(CopilotRules.evaluate(facts), today, now);
        } catch (RuntimeException failed) {
            log.warn("Proactive alerts could not read the copilot findings of company {}: {}", scope.companyId(),
                    failed.getClass().getSimpleName());
        }
        alerts.addAll(critical);

        if (!alerts.isEmpty()) {
            transactions.executeWithoutResult(status -> alerts.forEach(alert -> publisher.raise(scope, alert)));
        }
        return new ScanResult(true, risks.size(), critical.size(), alerts.size(), now);
    }

    /** The trips on the road rated HIGH, one alert each, keyed on the trip and the day. */
    static List<NotificationRequest> delayRiskAlerts(DelayRiskViews.TripsView view, LocalDate day,
            OffsetDateTime now) {
        List<NotificationRequest> alerts = new ArrayList<>();
        for (DelayRiskViews.TripRisk trip : view.trips()) {
            if (trip.band() != RiskBand.HIGH || !ON_THE_ROAD.equals(trip.tripStatus()) || trip.probability() == null) {
                continue;
            }
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("trip", trip.shipmentNumber());
            args.put("probability", Math.round(trip.probability() * 100));
            if (trip.worstStopSequence() != null) {
                args.put("stop", trip.worstStopSequence());
            }
            if (trip.expectedDelayMinutes() != null) {
                args.put("minutes", trip.expectedDelayMinutes());
            }
            if (trip.provenance() != null) {
                args.put("provenance", trip.provenance().name());
            }
            alerts.add(new NotificationRequest(NotificationType.AI_DELAY_RISK_HIGH, trip.tripId(),
                    trip.shipmentNumber(), NotificationType.AI_DELAY_RISK_HIGH.dedupeKey(trip.tripId(), day.toString()),
                    now, args));
        }
        return alerts;
    }

    /**
     * One alert per trip named by a CRITICAL finding, whichever finding names it first (findings are
     * ranked, so the worst one). An item that points at no trip (a fleet document) raises nothing.
     */
    static List<NotificationRequest> criticalFindingAlerts(List<Finding> findings, LocalDate day,
            OffsetDateTime now) {
        Set<UUID> seen = new LinkedHashSet<>();
        List<NotificationRequest> alerts = new ArrayList<>();
        for (Finding finding : findings) {
            if (finding.severity() != FindingSeverity.CRITICAL) {
                continue;
            }
            for (FindingItem item : finding.items()) {
                UUID tripId = tripIdOf(item.link());
                if (tripId == null || !seen.add(tripId)) {
                    continue;
                }
                String shipment = shipmentOf(item.reference());
                Map<String, Object> args = new LinkedHashMap<>();
                args.put("trip", shipment);
                args.put("finding", finding.code().name());
                if (item.kind() != null) {
                    args.put("kind", item.kind());
                }
                if (item.metric() != null) {
                    args.put("metric", item.metric());
                }
                alerts.add(new NotificationRequest(NotificationType.AI_CRITICAL_FINDING, tripId, shipment,
                        NotificationType.AI_CRITICAL_FINDING.dedupeKey(tripId, day.toString()), now, args));
            }
        }
        return alerts;
    }

    static UUID tripIdOf(String link) {
        if (link == null) {
            return null;
        }
        Matcher matcher = TRIP_LINK.matcher(link);
        if (!matcher.find()) {
            return null;
        }
        try {
            return UUID.fromString(matcher.group(1));
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    /** "SH-000123 #2 CLI-01" names a stop; the trip is the part before " #". */
    static String shipmentOf(String reference) {
        if (reference == null) {
            return null;
        }
        int hash = reference.indexOf(" #");
        return hash > 0 ? reference.substring(0, hash) : reference;
    }

    /** The caller's company, holding exactly the transport monitor's read and acting for no carrier. */
    static CompanyScope alertReader(CompanyScope scope) {
        return new CompanyScope(scope.companyId(), scope.companyCode(), scope.companyName(), scope.timeZone(),
                scope.organizationId(), scope.organizationCode(), scope.organizationName(),
                Set.of(Permission.MONITORING_TRANSPORT_READ));
    }
}
