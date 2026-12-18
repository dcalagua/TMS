package com.ebim.tms.intelligence.application.hub;

import com.ebim.tms.costing.application.OwnFleetCostProfileService;
import com.ebim.tms.costing.application.OwnFleetCostProfileView;
import com.ebim.tms.costing.application.OwnFleetProfileState;
import com.ebim.tms.intelligence.application.hub.AiValueCalculator.AiReadDay;
import com.ebim.tms.intelligence.application.hub.AiValueCalculator.OptimizationDay;
import com.ebim.tms.intelligence.application.hub.AiValueCalculator.RecoveryBucket;
import com.ebim.tms.intelligence.application.hub.AiValueCalculator.SatisfactionBucket;
import com.ebim.tms.intelligence.application.hub.AiValueCalculator.SatisfactionTotal;
import com.ebim.tms.intelligence.application.hub.AiValueViews.CostPerKmSource;
import com.ebim.tms.intelligence.application.hub.AiValueViews.CostPerKmView;
import com.ebim.tms.intelligence.application.hub.AiValueViews.ValueReportView;
import com.ebim.tms.intelligence.application.port.AiHubSettingsStore;
import com.ebim.tms.intelligence.application.port.AiUsageStatistics;
import com.ebim.tms.intelligence.domain.AiFeatures;
import com.ebim.tms.orders.application.DeliverySurveyReportService;
import com.ebim.tms.orders.application.DeliverySurveySummaryView;
import com.ebim.tms.planning.application.SequenceSavingsService;
import com.ebim.tms.planning.application.SequenceSavingsService.SequenceSaving;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.reference.EmissionFactorLookupPort;
import com.ebim.tms.shared.reference.EmissionFactorLookupPort.EmissionFactor;
import com.ebim.tms.shared.reference.SettlementKpiPort;
import com.ebim.tms.shared.reference.VehicleCapacityReference;
import com.ebim.tms.shared.reference.VehicleLookupPort;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * «Valor generado» (ADR-035 addendum "AI hub"): gathers the facts {@link AiValueCalculator} needs from
 * the modules that own them - through their application services and the shared lookup ports, never
 * their tables - and the company's assumptions, which it also lets an administrator change.
 *
 * <p>Each family is read only when the caller holds that family's own read permission (ADR-035 §5):
 * route optimisation under {@code planning.trip:read}, the freight audit under
 * {@code settlement.invoice:read}, delivery ratings under {@code orders.order:read}, own-fleet costs
 * under {@code costing.own_fleet:read}. A missing permission yields an unavailable metric, never a
 * zero that would read as "nothing saved".
 *
 * <p>No model call: the page is arithmetic over the company's data. Not transactional itself; each
 * read runs in its owner's read-only transaction.
 */
@Service
public class AiValueService {

    private static final Logger log = LoggerFactory.getLogger(AiValueService.class);

    static final long MAX_DAYS = 366;
    static final long DEFAULT_DAYS = 90;

    private final SequenceSavingsService sequenceSavings;
    private final VehicleLookupPort vehicleLookupPort;
    private final EmissionFactorLookupPort emissionFactorLookupPort;
    private final OwnFleetCostProfileService costProfiles;
    private final SettlementKpiPort settlementKpiPort;
    private final AiUsageStatistics usageStatistics;
    private final DeliverySurveyReportService surveyReports;
    private final AiHubSettingsStore settingsStore;
    private final AuditRecorder auditRecorder;
    private final AuditActorProvider actorProvider;
    private final Clock clock;

    public AiValueService(SequenceSavingsService sequenceSavings, VehicleLookupPort vehicleLookupPort,
            EmissionFactorLookupPort emissionFactorLookupPort, OwnFleetCostProfileService costProfiles,
            SettlementKpiPort settlementKpiPort, AiUsageStatistics usageStatistics,
            DeliverySurveyReportService surveyReports, AiHubSettingsStore settingsStore, AuditRecorder auditRecorder,
            AuditActorProvider actorProvider, Clock clock) {
        this.sequenceSavings = sequenceSavings;
        this.vehicleLookupPort = vehicleLookupPort;
        this.emissionFactorLookupPort = emissionFactorLookupPort;
        this.costProfiles = costProfiles;
        this.settlementKpiPort = settlementKpiPort;
        this.usageStatistics = usageStatistics;
        this.surveyReports = surveyReports;
        this.settingsStore = settingsStore;
        this.auditRecorder = auditRecorder;
        this.actorProvider = actorProvider;
        this.clock = clock;
    }

    // --- the report ----------------------------------------------------------------------------

    public ValueReportView report(CompanyScope scope, LocalDate from, LocalDate to) {
        LocalDate last = to == null ? scope.today() : to;
        LocalDate first = from == null ? last.minusDays(DEFAULT_DAYS - 1) : from;
        if (first.isAfter(last)) {
            throw new InvalidRequestException("'from' must not be after 'to'.");
        }
        if (ChronoUnit.DAYS.between(first, last) + 1 > MAX_DAYS) {
            throw new InvalidRequestException("The period may span at most " + MAX_DAYS + " days.");
        }
        AiValueAssumptions assumptions = settingsStore.load(scope.companyId()).assumptions();
        List<LocalDate[]> buckets = AiValueCalculator.buckets(first, last, AiValueCalculator.bucketing(first, last));

        AiValueCalculator.Facts facts = new AiValueCalculator.Facts(
                scope.has(Permission.PLANNING_TRIP_READ) ? optimization(scope, first, last) : null,
                scope.has(Permission.SETTLEMENT_INVOICE_READ) ? recovery(scope, buckets) : null,
                aiReads(scope, first, last),
                scope.has(Permission.ORDERS_ORDER_READ) ? satisfaction(scope, buckets) : null,
                scope.has(Permission.ORDERS_ORDER_READ) ? satisfactionTotal(scope, first, last) : null);
        return AiValueCalculator.compute(first, last, assumptions, costPerKm(scope, assumptions), facts,
                OffsetDateTime.now(clock));
    }

    /** Optimised trips per day and vehicle, each with its vehicle type's emission factor (V73). */
    List<OptimizationDay> optimization(CompanyScope scope, LocalDate from, LocalDate to) {
        List<SequenceSaving> rows = sequenceSavings.optimizedTrips(scope, from, to);
        Set<UUID> vehicleIds = rows.stream().map(SequenceSaving::vehicleId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, VehicleCapacityReference> vehicles = vehicleIds.isEmpty() ? Map.of()
                : vehicleLookupPort.findAllInCompany(vehicleIds, scope.companyId());
        Set<UUID> typeIds = vehicles.values().stream().map(VehicleCapacityReference::vehicleTypeId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, EmissionFactor> factors = typeIds.isEmpty() ? Map.of()
                : emissionFactorLookupPort.factorsOf(typeIds, scope.companyId());
        List<OptimizationDay> days = new ArrayList<>(rows.size());
        for (SequenceSaving row : rows) {
            VehicleCapacityReference vehicle = row.vehicleId() == null ? null : vehicles.get(row.vehicleId());
            EmissionFactor factor = vehicle == null || vehicle.vehicleTypeId() == null ? null
                    : factors.get(vehicle.vehicleTypeId());
            days.add(new OptimizationDay(row.planningDate(), row.trips(), row.baselineKm(), row.resultKm(),
                    row.savedKm(), factor == null ? null : factor.kgCo2ePerKm()));
        }
        return days;
    }

    /** The settlement KPI's refused differences, per bucket and currency (V64). */
    List<RecoveryBucket> recovery(CompanyScope scope, List<LocalDate[]> buckets) {
        List<RecoveryBucket> rows = new ArrayList<>();
        for (LocalDate[] bucket : buckets) {
            SettlementKpiPort.SettlementKpiTotals totals = settlementKpiPort.totals(scope.companyId(), bucket[0],
                    bucket[1]);
            Map<String, BigDecimal[]> byCurrency = new TreeMap<>();
            Map<String, Long> discrepancies = new TreeMap<>();
            for (SettlementKpiPort.CarrierSettlementTotals carrier : totals.byCarrier()) {
                if (carrier.currency() == null) {
                    continue;
                }
                String currency = carrier.currency().strip();
                BigDecimal[] sums = byCurrency.computeIfAbsent(currency,
                        key -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
                sums[0] = sums[0].add(carrier.amountObserved() == null ? BigDecimal.ZERO : carrier.amountObserved());
                sums[1] = sums[1].add(carrier.amountSaved() == null ? BigDecimal.ZERO : carrier.amountSaved());
                discrepancies.merge(currency, carrier.withDiscrepancy(), Long::sum);
            }
            byCurrency.forEach((currency, sums) -> rows.add(new RecoveryBucket(bucket[0], currency, sums[0], sums[1],
                    discrepancies.getOrDefault(currency, 0L))));
        }
        return rows;
    }

    /** Successful IA-2 and IA-4 calls per day, from the usage ledger (V77). */
    List<AiReadDay> aiReads(CompanyScope scope, LocalDate from, LocalDate to) {
        Map<LocalDate, long[]> byDay = new TreeMap<>();
        for (AiUsageStatistics.DailyUsage usage : usageStatistics.byDay(scope.companyId(), from, to, scope.zoneId())) {
            long[] counts = byDay.computeIfAbsent(usage.day(), day -> new long[2]);
            if (AiFeatures.DOCUMENT_READER.equals(usage.feature())) {
                counts[0] += usage.okCalls();
            } else if (AiFeatures.ORDER_INTAKE.equals(usage.feature())) {
                counts[1] += usage.okCalls();
            }
        }
        List<AiReadDay> days = new ArrayList<>(byDay.size());
        byDay.forEach((day, counts) -> days.add(new AiReadDay(day, counts[0], counts[1])));
        return days;
    }

    List<SatisfactionBucket> satisfaction(CompanyScope scope, List<LocalDate[]> buckets) {
        List<SatisfactionBucket> rows = new ArrayList<>();
        for (LocalDate[] bucket : buckets) {
            DeliverySurveySummaryView summary = surveyReports.summary(scope, bucket[0], bucket[1]);
            rows.add(new SatisfactionBucket(bucket[0], summary.count(), summary.averageRating()));
        }
        return rows;
    }

    SatisfactionTotal satisfactionTotal(CompanyScope scope, LocalDate from, LocalDate to) {
        DeliverySurveySummaryView summary = surveyReports.summary(scope, from, to);
        return new SatisfactionTotal(summary.count(), summary.averageRating(), summary.score());
    }

    /**
     * The company's setting when it typed one; else the average variable cost per km of its active,
     * current own-fleet cost profiles in the report currency (fuel + maintenance + depreciation per km);
     * else none.
     */
    CostPerKmView costPerKm(CompanyScope scope, AiValueAssumptions assumptions) {
        if (assumptions.costPerKm() != null) {
            return new CostPerKmView(assumptions.costPerKm(), assumptions.currency(), CostPerKmSource.SETTING, 0);
        }
        if (!scope.has(Permission.COSTING_OWN_FLEET_READ)) {
            return new CostPerKmView(null, assumptions.currency(), CostPerKmSource.NONE, 0);
        }
        try {
            List<BigDecimal> perKm = new ArrayList<>();
            for (OwnFleetCostProfileView profile : costProfiles.list(scope)) {
                if (!profile.active() || profile.state() != OwnFleetProfileState.ACTIVE
                        || !assumptions.currency().equalsIgnoreCase(String.valueOf(profile.currency()).strip())) {
                    continue;
                }
                BigDecimal variable = variablePerKm(profile);
                if (variable != null && variable.signum() > 0) {
                    perKm.add(variable);
                }
            }
            if (perKm.isEmpty()) {
                return new CostPerKmView(null, assumptions.currency(), CostPerKmSource.NONE, 0);
            }
            BigDecimal average = perKm.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                    .divide(BigDecimal.valueOf(perKm.size()), 4, RoundingMode.HALF_UP);
            return new CostPerKmView(average, assumptions.currency(), CostPerKmSource.OWN_FLEET_PROFILES, perKm.size());
        } catch (RuntimeException failed) {
            log.warn("Value report could not read the own-fleet cost profiles: {}", failed.getClass().getSimpleName());
            return new CostPerKmView(null, assumptions.currency(), CostPerKmSource.NONE, 0);
        }
    }

    static BigDecimal variablePerKm(OwnFleetCostProfileView profile) {
        if (profile.fuelPerKm() == null && profile.maintenancePerKm() == null && profile.depreciationPerKm() == null) {
            return null;
        }
        return nz(profile.fuelPerKm()).add(nz(profile.maintenancePerKm())).add(nz(profile.depreciationPerKm()));
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    // --- the settings --------------------------------------------------------------------------

    public AiHubSettings settings(CompanyScope scope) {
        return settingsStore.load(scope.companyId());
    }

    /**
     * Replaces the hub settings whole. Audited as a company UPDATE, like the AI switch (V77): an
     * assumption changes every money figure the page prints, so who changed it and when is kept.
     */
    @Transactional
    public AiHubSettings updateSettings(CompanyScope scope, AiHubSettingsRequest request) {
        UUID actorId = actorProvider.requireAppUserId();
        AiHubSettings before = settingsStore.load(scope.companyId());
        AiValueAssumptions assumptions = request.assumptions() == null ? before.assumptions()
                : request.assumptions().validated();
        boolean proactive = request.proactiveAlerts() == null ? before.proactiveAlerts() : request.proactiveAlerts();
        AiHubSettings after = new AiHubSettings(proactive, assumptions);
        settingsStore.save(scope.companyId(), after, actorId);

        Map<String, Object> changes = new LinkedHashMap<>();
        changes.put("aiHubSettings", true);
        if (before.proactiveAlerts() != after.proactiveAlerts()) {
            changes.put("aiProactiveAlertsFrom", before.proactiveAlerts());
            changes.put("aiProactiveAlerts", after.proactiveAlerts());
        }
        if (!before.assumptions().equals(after.assumptions())) {
            changes.put("aiValueAssumptionsChanged", true);
        }
        auditRecorder.record(scope, AuditAggregateType.COMPANY, scope.companyId(), AuditAction.UPDATE, changes);
        return after;
    }
}
