package com.ebim.tms.intelligence.application;

import com.ebim.tms.shared.audit.AuditActor;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The one door every AI feature goes through (ADR-035). In front of {@link AiAssistPort} it puts,
 * in this order: the installation switch, the company switch, the cache, the daily token budget
 * and, after the call, the usage ledger.
 *
 * <p><b>Not transactional, on purpose.</b> A model call takes seconds; holding a pooled connection
 * (and a tenant-scoped transaction) open across it would let a slow provider starve the API. The
 * ledger statements auto-commit on their own, inside the request's tenant scope.
 *
 * <p>Nothing here logs a prompt or a response - only feature, outcome and token counts.
 */
@Service
public class AiAssistant {

    private static final Logger log = LoggerFactory.getLogger(AiAssistant.class);

    private final AiAssistPort port;
    private final AiCompanySwitch companySwitch;
    private final AiUsageLedger ledger;
    private final AiResponseCache cache;
    private final AiProperties properties;
    private final AuditActorProvider actorProvider;
    private final Clock clock;

    public AiAssistant(AiAssistPort port, AiCompanySwitch companySwitch, AiUsageLedger ledger, AiResponseCache cache,
            AiProperties properties, AuditActorProvider actorProvider, Clock clock) {
        this.port = port;
        this.companySwitch = companySwitch;
        this.ledger = ledger;
        this.cache = cache;
        this.properties = properties;
        this.actorProvider = actorProvider;
        this.clock = clock;
    }

    /** Where this company stands: the first gate that says no, or {@link AiAvailability#ENABLED}. */
    public AiAvailability availability(CompanyScope scope) {
        AiAvailability installation = port.availability();
        if (installation != AiAvailability.ENABLED) {
            return installation;
        }
        return companySwitch.isEnabled(scope.companyId()) ? AiAvailability.ENABLED : AiAvailability.COMPANY_DISABLED;
    }

    public String model() {
        return port.model();
    }

    /** Tokens this company has spent today (UTC). */
    public long tokensUsedToday(CompanyScope scope) {
        return ledger.tokensSince(scope.companyId(), startOfUtcDay());
    }

    public long dailyTokenBudget() {
        return properties.dailyTokenBudget();
    }

    /**
     * Runs one request for the scope's company.
     *
     * @return {@code DISABLED} when a switch is off; otherwise the port's outcome (cached or fresh)
     * @throws AiBudgetExhaustedException when the company has spent its daily budget
     */
    public AiResult complete(CompanyScope scope, AiRequest request) {
        AiAvailability availability = availability(scope);
        if (availability != AiAvailability.ENABLED) {
            return AiResult.disabled(availability.name());
        }
        UUID companyId = scope.companyId();

        Optional<AiResult> cached = cache.find(companyId, request.feature(), request.cacheKey());
        if (cached.isPresent()) {
            return cached.get();
        }

        long budget = properties.dailyTokenBudget();
        if (budget > 0 && ledger.tokensSince(companyId, startOfUtcDay()) >= budget) {
            record(scope, request.feature(), port.model(), 0, 0, AiOutcome.BUDGET_EXHAUSTED, null);
            log.info("AI budget exhausted: company={} feature={}", companyId, request.feature());
            throw new AiBudgetExhaustedException();
        }

        long started = System.nanoTime();
        AiResult result;
        try {
            result = port.complete(request);
        } catch (RuntimeException unexpected) {
            // The port promises not to throw; if one does anyway the deterministic answer must survive.
            log.warn("AI port threw for feature {}: {}", request.feature(), unexpected.getClass().getSimpleName());
            result = AiResult.notOk(AiOutcome.FAILED, port.model(), 0, 0, unexpected.getClass().getSimpleName());
        }
        int durationMs = (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - started) / 1_000_000);

        if (result.outcome() != AiOutcome.DISABLED) {
            record(scope, request.feature(), result.model() == null ? port.model() : result.model(),
                    result.inputTokens(), result.outputTokens(), result.outcome(), durationMs);
        }
        log.info("AI call: company={} feature={} outcome={} in={} out={} ms={}", companyId, request.feature(),
                result.outcome(), result.inputTokens(), result.outputTokens(), durationMs);
        cache.store(companyId, request.feature(), request.cacheKey(), result);
        return result;
    }

    /**
     * One turn of a tool-using conversation for the scope's company (ADR-035 addendum). The same
     * gates as {@link #complete} - installation switch, company switch, daily budget - and one ledger
     * row per turn, so a question that took four turns is metered as four calls. Never cached: the
     * answer depends on live data the tools read.
     *
     * @return {@code DISABLED} when a switch is off; otherwise the port's turn
     * @throws AiBudgetExhaustedException when the company has spent its daily budget
     */
    public AiTurn converse(CompanyScope scope, AiConversationRequest request) {
        AiAvailability availability = availability(scope);
        if (availability != AiAvailability.ENABLED) {
            return AiTurn.disabled(availability.name());
        }
        UUID companyId = scope.companyId();
        long budget = properties.dailyTokenBudget();
        if (budget > 0 && ledger.tokensSince(companyId, startOfUtcDay()) >= budget) {
            record(scope, request.feature(), port.model(), 0, 0, AiOutcome.BUDGET_EXHAUSTED, null);
            log.info("AI budget exhausted: company={} feature={}", companyId, request.feature());
            throw new AiBudgetExhaustedException();
        }

        long started = System.nanoTime();
        AiTurn turn;
        try {
            turn = port.converse(request);
        } catch (RuntimeException unexpected) {
            log.warn("AI port threw for feature {}: {}", request.feature(), unexpected.getClass().getSimpleName());
            turn = AiTurn.notOk(AiOutcome.FAILED, port.model(), 0, 0, unexpected.getClass().getSimpleName());
        }
        if (turn == null) {
            turn = AiTurn.notOk(AiOutcome.FAILED, port.model(), 0, 0, "no turn");
        }
        int durationMs = (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - started) / 1_000_000);
        if (turn.outcome() != AiOutcome.DISABLED) {
            record(scope, request.feature(), turn.model() == null ? port.model() : turn.model(),
                    turn.inputTokens(), turn.outputTokens(), turn.outcome(), durationMs);
        }
        log.info("AI turn: company={} feature={} outcome={} toolCalls={} in={} out={} ms={}", companyId,
                request.feature(), turn.outcome(), turn.toolCalls().size(), turn.inputTokens(), turn.outputTokens(),
                durationMs);
        return turn;
    }

    /** Forgets this company's cached answers (its switch changed). */
    void forget(UUID companyId) {
        cache.evictCompany(companyId);
    }

    private void record(CompanyScope scope, String feature, String model, long in, long out, AiOutcome outcome,
            Integer durationMs) {
        UUID companyId = scope.companyId();
        try {
            UUID appUserId = actorProvider.current().map(AuditActor::appUserId).orElse(null);
            // A carrier-portal caller's row carries its carrier (V84): RLS lets a carrier transaction
            // write and read only its own carrier's metering.
            ledger.record(new AiUsageLedger.Entry(companyId, feature, model, in, out, outcome, appUserId, durationMs,
                    scope.carrierId()));
        } catch (RuntimeException failed) {
            // Metering never breaks the answer: the tokens are spent either way, and the next budget
            // check reads whatever did get written.
            log.warn("Could not record AI usage for company {} ({}): {}", companyId, feature,
                    failed.getClass().getSimpleName());
        }
    }

    private Instant startOfUtcDay() {
        return LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC).atStartOfDay().toInstant(ZoneOffset.UTC);
    }
}
