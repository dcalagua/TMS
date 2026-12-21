package com.ebim.tms.intelligence.application.hub;

import static com.ebim.tms.intelligence.application.hub.AiHubView.CapabilityKind.ALGORITHM;
import static com.ebim.tms.intelligence.application.hub.AiHubView.CapabilityKind.LANGUAGE_MODEL;
import static com.ebim.tms.intelligence.application.hub.AiHubView.CapabilityKind.STATISTICAL;

import com.ebim.tms.intelligence.application.AiFeatureSwitches;
import com.ebim.tms.intelligence.application.AiSettingsService;
import com.ebim.tms.intelligence.application.AiSettingsView;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskPredictor;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskProperties;
import com.ebim.tms.intelligence.application.hub.AiHubView.Capability;
import com.ebim.tms.intelligence.application.hub.AiHubView.CapabilityKind;
import com.ebim.tms.intelligence.application.hub.AiHubView.FeatureUsage;
import com.ebim.tms.intelligence.application.port.AiHubSettingsStore;
import com.ebim.tms.intelligence.application.port.AiUsageStatistics;
import com.ebim.tms.intelligence.application.port.DelayRiskModelStore;
import com.ebim.tms.intelligence.domain.AiAvailability;
import com.ebim.tms.intelligence.domain.AiFeatures;
import com.ebim.tms.intelligence.domain.delayrisk.DelayRiskModel;
import com.ebim.tms.planning.application.SequenceSavingsService;
import com.ebim.tms.planning.application.SequenceSavingsService.SequenceSaving;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The «Centro de IA» (ADR-035 addendum "AI hub"): one place that lists every AI capability TMS has,
 * where it lives, whether it works for this company and why, and what it cost. Reads the AI switches,
 * the usage ledger (V77), the delay-risk model (V84), the optimised trips (V78) and the hub settings
 * (V90). Calls no model; writes nothing.
 */
@Service
public class AiHubService {

    private static final Logger log = LoggerFactory.getLogger(AiHubService.class);

    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

    /** One capability as the catalogue knows it; status and usage are filled per company. */
    private record Definition(String code, CapabilityKind kind, String feature, String link,
            Predicate<CompanyScope> access) {
    }

    private static Predicate<CompanyScope> all(Permission... permissions) {
        return scope -> {
            for (Permission permission : permissions) {
                if (!scope.has(permission)) {
                    return false;
                }
            }
            return true;
        };
    }

    private static Predicate<CompanyScope> copilotAnd(Permission... anyOf) {
        return scope -> {
            if (!scope.has(Permission.INTELLIGENCE_COPILOT_READ)) {
                return false;
            }
            for (Permission permission : anyOf) {
                if (scope.has(permission)) {
                    return true;
                }
            }
            return anyOf.length == 0;
        };
    }

    /** The hub's catalogue, in the order it shows them: what reads, explains, predicts and proposes. */
    private static final List<Definition> CATALOGUE = List.of(
            new Definition("CONTROL_TOWER_COPILOT", LANGUAGE_MODEL, AiFeatures.CONTROL_TOWER_BRIEFING, "/control-tower",
                    copilotAnd(Permission.MONITORING_TRANSPORT_READ)),
            new Definition("ASK_TMS", LANGUAGE_MODEL, AiFeatures.ASK_TMS, null, copilotAnd()),
            new Definition("DELAY_RISK", STATISTICAL, null, "/live-map",
                    copilotAnd(Permission.MONITORING_TRANSPORT_READ)),
            new Definition("DISCREPANCY_EXPLAINER", LANGUAGE_MODEL, AiFeatures.SETTLEMENT_DISCREPANCY_EXPLANATION,
                    "/settlement", copilotAnd(Permission.SETTLEMENT_INVOICE_READ)),
            new Definition("DOCUMENT_READER", LANGUAGE_MODEL, AiFeatures.DOCUMENT_READER, "/settlement",
                    copilotAnd(Permission.SETTLEMENT_INVOICE_MANAGE, Permission.ORDERS_ORDER_READ,
                            Permission.PLANNING_DOCUMENT_DELIVERY_READ)),
            new Definition("ORDER_INTAKE", LANGUAGE_MODEL, AiFeatures.ORDER_INTAKE, "/orders",
                    copilotAnd(Permission.ORDERS_ORDER_MANAGE)),
            new Definition("ADDRESS_NORMALIZER", LANGUAGE_MODEL, AiFeatures.ADDRESS_NORMALIZER, "/masters/locations",
                    copilotAnd(Permission.MASTERDATA_LOCATION_MANAGE)),
            new Definition("ROUTE_STOP_ASSISTANT", LANGUAGE_MODEL, AiFeatures.ROUTE_STOP_SEQUENCE, "/masters/routes",
                    all(Permission.MASTERDATA_ROUTE_MANAGE)),
            new Definition("ROUTE_OPTIMIZATION", ALGORITHM, null, "/trips", all(Permission.PLANNING_TRIP_READ)),
            new Definition("DRIVER_ASSISTANT", LANGUAGE_MODEL, AiFeatures.DRIVER_INCIDENT_ASSIST, null, scope -> true),
            new Definition("PROACTIVE_ALERTS", ALGORITHM, null, "/ai", copilotAnd()));

    private final AiSettingsService settingsService;
    private final AiUsageStatistics usageStatistics;
    private final DelayRiskModelStore delayRiskModels;
    private final DelayRiskProperties delayRiskProperties;
    private final SequenceSavingsService sequenceSavings;
    private final AiHubSettingsStore settingsStore;
    private final ProactiveAlertProperties proactiveProperties;
    private final AiFeatureSwitches featureSwitches;
    private final Clock clock;

    public AiHubService(AiSettingsService settingsService, AiUsageStatistics usageStatistics,
            DelayRiskModelStore delayRiskModels, DelayRiskProperties delayRiskProperties,
            SequenceSavingsService sequenceSavings, AiHubSettingsStore settingsStore,
            ProactiveAlertProperties proactiveProperties, AiFeatureSwitches featureSwitches, Clock clock) {
        this.settingsService = settingsService;
        this.usageStatistics = usageStatistics;
        this.delayRiskModels = delayRiskModels;
        this.delayRiskProperties = delayRiskProperties;
        this.sequenceSavings = sequenceSavings;
        this.settingsStore = settingsStore;
        this.proactiveProperties = proactiveProperties;
        this.featureSwitches = featureSwitches == null ? AiFeatureSwitches.allOn() : featureSwitches;
        this.clock = clock;
    }

    public AiHubView hub(CompanyScope scope) {
        AiSettingsView ai = settingsService.view(scope);
        AiHubSettings hubSettings = settingsStore.load(scope.companyId());
        Instant startOfUtcDay = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC).atStartOfDay()
                .toInstant(ZoneOffset.UTC);
        LocalDate today = scope.today();
        LocalDate monthStart = today.withDayOfMonth(1);
        Instant startOfMonth = monthStart.atStartOfDay(scope.zoneId()).toInstant();

        List<AiUsageStatistics.FeatureUsage> todayUsage = usageStatistics.byFeatureSince(scope.companyId(), startOfUtcDay);
        List<AiUsageStatistics.FeatureUsage> monthUsage = usageStatistics.byFeatureSince(scope.companyId(), startOfMonth);
        Map<String, AiUsageStatistics.FeatureUsage> monthByFeature = monthUsage.stream()
                .collect(Collectors.toMap(AiUsageStatistics.FeatureUsage::feature, Function.identity(), (a, b) -> a));
        Map<String, Instant> lastUse = usageStatistics.lastUse(scope.companyId()).stream()
                .filter(usage -> usage.lastUsedAt() != null)
                .collect(Collectors.toMap(AiUsageStatistics.FeatureUsage::feature,
                        AiUsageStatistics.FeatureUsage::lastUsedAt, (a, b) -> a));

        List<Capability> capabilities = new ArrayList<>();
        for (Definition definition : CATALOGUE) {
            capabilities.add(capability(definition, scope, ai, hubSettings, monthByFeature, lastUse, monthStart, today));
        }

        long tokensToday = todayUsage.stream().mapToLong(AiUsageStatistics.FeatureUsage::tokens).sum();
        long tokensMonth = monthUsage.stream().mapToLong(AiUsageStatistics.FeatureUsage::tokens).sum();
        long callsMonth = monthUsage.stream().mapToLong(AiUsageStatistics.FeatureUsage::calls).sum();
        BigDecimal price = hubSettings.assumptions().aiCostPerMillionTokens();
        AiHubView.Usage usage = new AiHubView.Usage(ai.dailyTokenBudget(), ai.tokensUsedToday(), tokensMonth, callsMonth,
                features(todayUsage), features(monthUsage), price, hubSettings.assumptions().aiCostCurrency(),
                cost(tokensToday, price), cost(tokensMonth, price));
        AiHubView.Proactive proactive = new AiHubView.Proactive(hubSettings.proactiveAlerts(),
                proactiveProperties.enabled(), proactiveProperties.interval().toMinutes());
        List<AiHubView.FeatureSwitch> switches = AiFeatures.ALL.stream()
                .map(feature -> new AiHubView.FeatureSwitch(feature, featureSwitches.isEnabled(feature),
                        AiHubView.FeatureSwitch.property(feature)))
                .toList();
        return new AiHubView(OffsetDateTime.now(clock), ai.availability(), ai.installationEnabled(), ai.companyEnabled(),
                ai.model(), capabilities, usage, proactive, switches);
    }

    private Capability capability(Definition definition, CompanyScope scope, AiSettingsView ai, AiHubSettings hub,
            Map<String, AiUsageStatistics.FeatureUsage> monthByFeature, Map<String, Instant> lastUse,
            LocalDate monthStart, LocalDate today) {
        boolean accessible = definition.access().test(scope);
        Map<String, Object> detail = new LinkedHashMap<>();
        if (definition.kind() == CapabilityKind.LANGUAGE_MODEL) {
            AiUsageStatistics.FeatureUsage month = monthByFeature.get(definition.feature());
            AiAvailability effective = effective(ai.availability(), definition.feature());
            boolean on = effective == AiAvailability.ENABLED;
            if ("DRIVER_ASSISTANT".equals(definition.code())) {
                detail.put("where", "CARRIER_PORTAL");
            }
            boolean switchOn = featureSwitches.isEnabled(definition.feature());
            detail.put("featureSwitch", switchOn);
            if (!switchOn) {
                detail.put("featureSwitchProperty", AiHubView.FeatureSwitch.property(definition.feature()));
            }
            return new Capability(definition.code(), definition.kind(), definition.feature(), on,
                    effective.name(), definition.link(), accessible, lastUse.get(definition.feature()),
                    month == null ? 0L : month.calls(), month == null ? 0L : month.okCalls(),
                    month == null ? 0L : month.tokens(), detail);
        }
        return switch (definition.code()) {
            case "DELAY_RISK" -> delayRisk(definition, scope, accessible, detail);
            case "ROUTE_OPTIMIZATION" -> routeOptimization(definition, scope, accessible, detail, monthStart, today);
            default -> new Capability(definition.code(), definition.kind(), null, hub.proactiveAlerts(),
                    hub.proactiveAlerts() ? "PROACTIVE_ON" : "PROACTIVE_OFF", definition.link(), accessible, null,
                    null, null, null, Map.of("scheduled", proactiveProperties.enabled(),
                            "intervalMinutes", proactiveProperties.interval().toMinutes()));
        };
    }

    /**
     * A language-model capability's verdict: the installation's answer first, then the operator's kill
     * switch for that feature ({@code FEATURE_DISABLED}), then the company's switch - the order
     * {@code AiAssistant.availability(scope, feature)} checks them in.
     */
    private AiAvailability effective(AiAvailability company, String feature) {
        if (company == AiAvailability.INSTALLATION_DISABLED || company == AiAvailability.NOT_CONFIGURED) {
            return company;
        }
        return featureSwitches.isEnabled(feature) ? company : AiAvailability.FEATURE_DISABLED;
    }

    /** Always on: a fitted model answers when it has enough history, the rule otherwise (ADR-036 §2). */
    private Capability delayRisk(Definition definition, CompanyScope scope, boolean accessible,
            Map<String, Object> detail) {
        DelayRiskModel model = null;
        try {
            model = delayRiskModels.load(scope.companyId()).orElse(null);
        } catch (RuntimeException failed) {
            log.warn("AI hub could not read the delay-risk model: {}", failed.getClass().getSimpleName());
        }
        DelayRiskPredictor.Settings settings = delayRiskProperties.settings();
        boolean history = model != null && DelayRiskPredictor.usable(model, settings);
        detail.put("sampleSize", model == null ? 0 : model.sampleSize());
        detail.put("minSamples", settings.minSamples());
        return new Capability(definition.code(), definition.kind(), null, true, history ? "HISTORY" : "RULE",
                definition.link(), accessible, model == null || model.fittedAt() == null ? null
                        : model.fittedAt().toInstant(), null, null, null, detail);
    }

    /** Always on (ADR-034); its use this month is the optimised trips, read under planning's permission. */
    private Capability routeOptimization(Definition definition, CompanyScope scope, boolean accessible,
            Map<String, Object> detail, LocalDate monthStart, LocalDate today) {
        Instant last = null;
        Long trips = null;
        if (scope.has(Permission.PLANNING_TRIP_READ)) {
            try {
                List<SequenceSaving> month = sequenceSavings.optimizedTrips(scope, monthStart, today);
                trips = month.stream().mapToLong(SequenceSaving::trips).sum();
                BigDecimal saved = month.stream().map(SequenceSaving::savedKm).reduce(BigDecimal.ZERO, BigDecimal::add);
                detail.put("optimizedTripsThisMonth", trips);
                detail.put("kmSavedThisMonth", saved.setScale(1, RoundingMode.HALF_UP));
                last = month.stream().map(SequenceSaving::planningDate).max(LocalDate::compareTo)
                        .map(day -> day.atStartOfDay(scope.zoneId()).toInstant()).orElse(null);
            } catch (RuntimeException failed) {
                log.warn("AI hub could not read the optimised trips: {}", failed.getClass().getSimpleName());
            }
        }
        return new Capability(definition.code(), definition.kind(), null, true, "ALWAYS_ON", definition.link(),
                accessible, last, trips, null, null, detail);
    }

    private static List<FeatureUsage> features(List<AiUsageStatistics.FeatureUsage> usage) {
        return usage.stream()
                .map(row -> new FeatureUsage(row.feature(), row.calls(), row.okCalls(), row.tokens()))
                .sorted((a, b) -> Long.compare(b.tokens(), a.tokens()))
                .toList();
    }

    static BigDecimal cost(long tokens, BigDecimal pricePerMillion) {
        if (pricePerMillion == null) {
            return null;
        }
        return BigDecimal.valueOf(tokens).multiply(pricePerMillion).divide(MILLION, 4, RoundingMode.HALF_UP);
    }
}
