package com.ebim.tms.planning.application;

import com.ebim.tms.shared.cache.TenantReadCache;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * The two reads every signed-in office user triggers without asking, held for a few seconds
 * (workstream E2, {@code docs/performance/SCALE_10K_2026-12.md} section 4.4).
 *
 * <ul>
 *   <li><b>The control tower overview</b> feeds the navigation counters of the app shell on every
 *       screen, the home page and the tower itself, each polling once a minute, and the copilot
 *       briefing reads it again. Twenty dispatchers of one company asked the same question twenty
 *       times a minute. Held {@code tms.performance.read-cache.control-tower-ttl} (15 s).</li>
 *   <li><b>The KPI report</b> is the home page's chart: a 30-day aggregate over ~300,000 orders and
 *       stops that cost one to two seconds on the scale dataset, recomputed on every visit to the
 *       home page. Held {@code tms.performance.read-cache.kpi-ttl} (60 s).</li>
 * </ul>
 *
 * <p>Keyed by everything in the {@link CompanyScope} that changes the answer (see
 * {@link TenantReadCache}) plus the filter and the company's "today", so a cached answer is exactly
 * what the same person would have been shown a few seconds earlier. The writes are unchanged and
 * always go to the services; the staleness is bounded by the TTL and is the whole cost.
 */
@Service
public class CachedMonitoringReads {

    private static final int MAX_ENTRIES = 2_000;

    private final ControlTowerService controlTowerService;
    private final KpiService kpiService;
    private final TenantReadCache<ControlTowerView> towers;
    private final TenantReadCache<KpiReportView> kpis;

    public CachedMonitoringReads(ControlTowerService controlTowerService, KpiService kpiService, Clock clock,
            @Value("${tms.performance.read-cache.control-tower-ttl:15s}") Duration towerTtl,
            @Value("${tms.performance.read-cache.kpi-ttl:60s}") Duration kpiTtl) {
        this.controlTowerService = controlTowerService;
        this.kpiService = kpiService;
        this.towers = new TenantReadCache<>(towerTtl, MAX_ENTRIES, clock);
        this.kpis = new TenantReadCache<>(kpiTtl, MAX_ENTRIES, clock);
    }

    public ControlTowerView overview(CompanyScope scope, ControlTowerFilter filter) {
        ControlTowerFilter effective = filter == null ? new ControlTowerFilter(null, null, null, null) : filter;
        String key = scope.today() + "|" + effective.date() + "|" + effective.originId() + "|" + effective.carrierId()
                + "|" + effective.status();
        return towers.get(scope, key, () -> controlTowerService.overview(scope, filter));
    }

    public KpiReportView kpis(CompanyScope scope, KpiFilter filter) {
        KpiFilter effective = filter == null ? new KpiFilter(null, null) : filter;
        String key = scope.today() + "|" + effective.from() + "|" + effective.to();
        return kpis.get(scope, key, () -> kpiService.report(scope, filter));
    }
}
