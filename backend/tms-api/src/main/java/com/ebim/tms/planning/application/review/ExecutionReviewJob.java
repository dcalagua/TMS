package com.ebim.tms.planning.application.review;

import com.ebim.tms.planning.application.port.ExecutionReviewStorePort;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.CompanyScopeLoader;
import com.ebim.tms.shared.security.SystemJobAuthentication;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Reviews completed trips in the background (ADR-047), so the office's reports have every trip of the
 * period without anybody pressing «Recalcular». ON by default ({@code tms.execution-review.job-enabled});
 * cheap: it visits only companies with completed trips of the last {@code job-lookback-days} that have no
 * current review, and at most {@code job-batch-size} trips per company per run.
 *
 * <p>The question "which companies" is asked on the owner connection, as the other sweeps ask theirs; each
 * company's work runs bound to it ({@link SystemJobAuthentication}), so RLS applies to every read and
 * write. One trip failing does not stop the rest.
 */
@Component
@ConditionalOnProperty(prefix = "tms.execution-review", name = "job-enabled", havingValue = "true",
        matchIfMissing = true)
public class ExecutionReviewJob {

    static final String ACTOR_LABEL = "execution-review";

    private static final Logger log = LoggerFactory.getLogger(ExecutionReviewJob.class);

    private final ExecutionReviewStorePort store;
    private final ExecutionReviewService service;
    private final CompanyScopeLoader companyScopeLoader;
    private final ExecutionReviewProperties properties;
    private final Clock clock;

    public ExecutionReviewJob(ExecutionReviewStorePort store, ExecutionReviewService service,
            CompanyScopeLoader companyScopeLoader, ExecutionReviewProperties properties, Clock clock) {
        this.store = store;
        this.service = service;
        this.companyScopeLoader = companyScopeLoader;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${tms.execution-review.job-interval:5m}",
            initialDelayString = "${tms.execution-review.job-initial-delay:2m}")
    public void reviewCompletedTrips() {
        OffsetDateTime since = OffsetDateTime.now(clock).minusDays(properties.jobLookbackDays());
        List<UUID> companies;
        try {
            companies = store.companiesWithTripsToReview(since, ExecutionReviewAnalyzer.VERSION);
        } catch (RuntimeException failure) {
            log.warn("The execution review could not list companies; the next run retries", failure);
            return;
        }
        int reviewed = 0;
        for (UUID companyId : companies) {
            Optional<CompanyScope> scope = companyScopeLoader.loadActiveCompanyScope(companyId);
            if (scope.isEmpty()) {
                continue;
            }
            reviewed += SystemJobAuthentication.runAs(scope.get(), ACTOR_LABEL, () -> reviewCompany(scope.get(), since));
        }
        if (reviewed > 0) {
            log.info("Execution review: {} trips reviewed in {} companies", reviewed, companies.size());
        }
    }

    private int reviewCompany(CompanyScope scope, OffsetDateTime since) {
        int reviewed = 0;
        for (UUID tripId : store.tripsToReview(scope.companyId(), since, ExecutionReviewAnalyzer.VERSION,
                properties.jobBatchSize())) {
            try {
                service.recompute(scope, tripId);
                reviewed++;
            } catch (RuntimeException failure) {
                log.warn("The execution review of trip {} failed; the next run retries", tripId, failure);
            }
        }
        return reviewed;
    }
}
