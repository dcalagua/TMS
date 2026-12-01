package com.ebim.tms.intelligence.infrastructure;

import com.ebim.tms.intelligence.application.hub.ProactiveAiAlertService;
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
 * The proactive AI sweep (ADR-035 addendum "AI hub"). OFF by default
 * ({@code tms.ai.proactive.enabled=false}); {@code POST /intelligence/hub/proactive/scan} runs it for
 * one company on request either way.
 *
 * <p>Bounded like {@link DelayRiskFitJob}: it visits only the companies that ran trips since
 * yesterday - one cross-tenant question on the owner connection - and sweeps each one bound to that
 * company ({@link SystemJobAuthentication}), so RLS applies to every read and to the alerts written.
 * One company failing does not stop the others. No model is called and no token is spent.
 */
@Component
@ConditionalOnProperty(prefix = "tms.ai.proactive", name = "enabled", havingValue = "true")
public class ProactiveAiAlertJob {

    static final String ACTOR_LABEL = "ai-proactive-alerts";

    private static final Logger log = LoggerFactory.getLogger(ProactiveAiAlertJob.class);

    private final ProactiveAiAlertService service;
    private final StopPunctualityService punctuality;
    private final CompanyScopeLoader companyScopeLoader;

    public ProactiveAiAlertJob(ProactiveAiAlertService service, StopPunctualityService punctuality,
            CompanyScopeLoader companyScopeLoader) {
        this.service = service;
        this.punctuality = punctuality;
        this.companyScopeLoader = companyScopeLoader;
    }

    @Scheduled(fixedDelayString = "${tms.ai.proactive.interval:PT10M}", initialDelayString = "PT2M")
    public void sweep() {
        List<UUID> companies;
        try {
            companies = punctuality.companiesWithTripsRunSince(LocalDate.now(ZoneOffset.UTC).minusDays(1));
        } catch (RuntimeException failure) {
            log.warn("The proactive AI sweep could not list companies; the next run retries", failure);
            return;
        }
        int raised = 0;
        for (UUID companyId : companies) {
            Optional<CompanyScope> scope = companyScopeLoader.loadActiveCompanyScope(companyId);
            if (scope.isEmpty()) {
                continue;
            }
            try {
                raised += SystemJobAuthentication.runAs(scope.get(), ACTOR_LABEL,
                        () -> service.scan(scope.get())).raised();
            } catch (RuntimeException failure) {
                log.warn("The proactive AI sweep failed for company {}; the next run retries", companyId, failure);
            }
        }
        log.info("Proactive AI sweep: {} companies, {} alerts offered", companies.size(), raised);
    }
}
