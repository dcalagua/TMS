package com.ebim.tms.intelligence.infrastructure;

import com.ebim.tms.intelligence.application.delayrisk.DelayRiskProperties;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskService;
import com.ebim.tms.planning.application.StopPunctualityService;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.CompanyScopeLoader;
import com.ebim.tms.shared.security.SystemJobAuthentication;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The nightly delay-risk fit (ADR-036 section 4). OFF by default
 * ({@code tms.delay-risk.fit.enabled=false}): a company's model is fitted on request
 * ({@code POST /intelligence/delay-risk/fit}) whether or not this runs.
 *
 * <p>Bounded: it visits only the companies that ran trips inside the look-back window - one
 * cross-tenant question on the owner connection, as the demo simulator and the tender waterfall ask
 * theirs - and fits each one bound to that company ({@link SystemJobAuthentication}), so RLS applies
 * to every read and to the write. One company failing does not stop the others.
 */
@Component
@ConditionalOnProperty(prefix = "tms.delay-risk.fit", name = "enabled", havingValue = "true")
public class DelayRiskFitJob {

    static final String ACTOR_LABEL = "delay-risk-fit";

    private static final Logger log = LoggerFactory.getLogger(DelayRiskFitJob.class);

    private final DelayRiskService service;
    private final StopPunctualityService punctuality;
    private final CompanyScopeLoader companyScopeLoader;
    private final DelayRiskProperties properties;

    public DelayRiskFitJob(DelayRiskService service, StopPunctualityService punctuality,
            CompanyScopeLoader companyScopeLoader, DelayRiskProperties properties) {
        this.service = service;
        this.punctuality = punctuality;
        this.companyScopeLoader = companyScopeLoader;
        this.properties = properties;
    }

    @Scheduled(cron = "${tms.delay-risk.fit.cron:0 30 3 * * *}")
    public void fitAll() {
        LocalDate since = LocalDate.now(ZoneOffset.UTC).minusDays(properties.fit().lookbackDays());
        List<UUID> companies;
        try {
            companies = punctuality.companiesWithTripsRunSince(since);
        } catch (RuntimeException failure) {
            log.warn("The delay-risk fit could not list companies; the next run retries", failure);
            return;
        }
        int fitted = 0;
        for (UUID companyId : companies) {
            Optional<CompanyScope> scope = companyScopeLoader.loadActiveCompanyScope(companyId);
            if (scope.isEmpty()) {
                continue;
            }
            try {
                SystemJobAuthentication.runAs(scope.get(), ACTOR_LABEL, () -> service.fit(scope.get()));
                fitted++;
            } catch (RuntimeException failure) {
                log.warn("The delay-risk fit failed for company {}; the next run retries", companyId, failure);
            }
        }
        log.info("Delay-risk fit: {} of {} companies fitted", fitted, companies.size());
    }
}
