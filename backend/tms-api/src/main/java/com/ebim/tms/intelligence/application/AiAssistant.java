package com.ebim.tms.intelligence.application;

import com.ebim.tms.intelligence.application.port.AiAssistPort;
import com.ebim.tms.intelligence.application.port.AiCompanySwitch;
import com.ebim.tms.intelligence.application.port.AiUsageLedger;
import com.ebim.tms.intelligence.domain.AiAvailability;
import com.ebim.tms.intelligence.domain.AiFeatures;
import com.ebim.tms.intelligence.domain.AiOutcome;
import com.ebim.tms.intelligence.domain.AiRequest;
import com.ebim.tms.intelligence.domain.AiResult;
import com.ebim.tms.intelligence.domain.AiTurn;
import com.ebim.tms.shared.audit.AuditActor;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.security.CompanyScope;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The one door every AI feature goes through (ADR-035). In front of {@link AiAssistPort} it puts,
 * in this order: the installation switch, the feature's kill switch ({@link AiFeatureSwitches}), the
 * company switch, the cache, the daily token budget and, after the call, the usage ledger.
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

    /**
     * What one call is assumed to spend while it is in flight, on top of its output ceiling (security
     * review 2026-11-30, NS-06): the ledger row is written only after the provider answers, so without a
     * reservation fifty concurrent questions all pass a budget that has room for one.
     */
    static final long INPUT_RESERVATION_TOKENS = 8_000;

    /** A carrier's own daily share of the company budget (NS-06): one carrier cannot spend the office's day. */
    static final int CARRIER_SHARE_PERCENT = 25;

    /**
     * One per metered call, tagged {@code feature} and {@code outcome} ({@link AiOutcome}, lower case):
     * the operational view of {@code tms.ai_usage}, without a company. {@code budget_exhausted} climbing is
     * a company that has used its day (or a budget set too low); {@code refused} and {@code failed} are the
     * provider declining or failing. {@code disabled} is never counted: no call was made.
     */
    static final String CALLS_METRIC = "tms.ai.calls";

    private final AiAssistPort port;
    private final AiCompanySwitch companySwitch;
    private final AiUsageLedger ledger;
    private final AiResponseCache cache;
    private final AiProperties properties;
    private final AuditActorProvider actorProvider;
    private final Clock clock;
    private final AiFeatureSwitches featureSwitches;
    private final MeterRegistry meterRegistry;
    /** Tokens reserved by calls in flight, per company, on this instance. */
    private final ConcurrentHashMap<UUID, AtomicLong> inFlight = new ConcurrentHashMap<>();

    public AiAssistant(AiAssistPort port, AiCompanySwitch companySwitch, AiUsageLedger ledger, AiResponseCache cache,
            AiProperties properties, AuditActorProvider actorProvider, Clock clock, AiFeatureSwitches featureSwitches,
            MeterRegistry meterRegistry) {
        this.port = port;
        this.companySwitch = companySwitch;
        this.ledger = ledger;
        this.cache = cache;
        this.properties = properties;
        this.actorProvider = actorProvider;
        this.clock = clock;
        this.featureSwitches = featureSwitches == null ? AiFeatureSwitches.allOn() : featureSwitches;
        List<String> unknown = this.featureSwitches.unknownKeys(AiFeatures.ALL);
        if (!unknown.isEmpty()) {
            log.warn("tms.ai.features names no known AI feature for {}: those switches change nothing (known: {})",
                    unknown, AiFeatures.ALL);
        }
        AiFeatures.ALL.stream().filter(feature -> !this.featureSwitches.isEnabled(feature))
                .forEach(feature -> log.warn("AI feature {} is switched off by tms.ai.features", feature));
        this.meterRegistry = meterRegistry;
    }

    /** Where this company stands: the first gate that says no, or {@link AiAvailability#ENABLED}. */
    public AiAvailability availability(CompanyScope scope) {
        AiAvailability installation = port.availability();
        if (installation != AiAvailability.ENABLED) {
            return installation;
        }
        return companySwitch.isEnabled(scope.companyId()) ? AiAvailability.ENABLED : AiAvailability.COMPANY_DISABLED;
    }

    /**
     * Where this company stands for one feature: the installation, then the operator's kill switch for
     * that feature ({@link AiAvailability#FEATURE_DISABLED}), then the company's switch. A feature asks
     * this before doing any work for the model.
     */
    public AiAvailability availability(CompanyScope scope, String feature) {
        AiAvailability installation = port.availability();
        if (installation != AiAvailability.ENABLED) {
            return installation;
        }
        if (!featureSwitches.isEnabled(feature)) {
            return AiAvailability.FEATURE_DISABLED;
        }
        return companySwitch.isEnabled(scope.companyId()) ? AiAvailability.ENABLED : AiAvailability.COMPANY_DISABLED;
    }

    /** The operator's kill switch for one feature ({@code tms.ai.features.<code>.enabled}), whatever the company. */
    public boolean isFeatureEnabled(String feature) {
        return featureSwitches.isEnabled(feature);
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
        AiAvailability availability = availability(scope, request.feature());
        if (availability != AiAvailability.ENABLED) {
            return AiResult.disabled(availability.name());
        }
        UUID companyId = scope.companyId();

        Optional<AiResult> cached = cache.find(companyId, request.feature(), request.cacheKey());
        if (cached.isPresent()) {
            return cached.get();
        }

        long started = System.nanoTime();
        AiResult result;
        try (Reservation held = reserve(scope, request.feature())) {
            try {
                result = port.complete(request);
            } catch (RuntimeException unexpected) {
                // The port promises not to throw; if one does anyway the deterministic answer must survive.
                log.warn("AI port threw for feature {}: {}", request.feature(), unexpected.getClass().getSimpleName());
                result = AiResult.notOk(AiOutcome.FAILED, port.model(), 0, 0, unexpected.getClass().getSimpleName());
            }
            // Metered before the reservation is released, so the budget always sees one or the other.
            if (result.outcome() != AiOutcome.DISABLED) {
                record(scope, request.feature(), result.model() == null ? port.model() : result.model(),
                        result.inputTokens(), result.outputTokens(), result.outcome(), elapsedMs(started));
            }
        }
        int durationMs = elapsedMs(started);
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
        AiAvailability availability = availability(scope, request.feature());
        if (availability != AiAvailability.ENABLED) {
            return AiTurn.disabled(availability.name());
        }
        UUID companyId = scope.companyId();

        long started = System.nanoTime();
        AiTurn turn;
        try (Reservation held = reserve(scope, request.feature())) {
            try {
                turn = port.converse(request);
            } catch (RuntimeException unexpected) {
                log.warn("AI port threw for feature {}: {}", request.feature(), unexpected.getClass().getSimpleName());
                turn = AiTurn.notOk(AiOutcome.FAILED, port.model(), 0, 0, unexpected.getClass().getSimpleName());
            }
            if (turn == null) {
                turn = AiTurn.notOk(AiOutcome.FAILED, port.model(), 0, 0, "no turn");
            }
            if (turn.outcome() != AiOutcome.DISABLED) {
                record(scope, request.feature(), turn.model() == null ? port.model() : turn.model(),
                        turn.inputTokens(), turn.outputTokens(), turn.outcome(), elapsedMs(started));
            }
        }
        int durationMs = elapsedMs(started);
        log.info("AI turn: company={} feature={} outcome={} toolCalls={} in={} out={} ms={}", companyId,
                request.feature(), turn.outcome(), turn.toolCalls().size(), turn.inputTokens(), turn.outputTokens(),
                durationMs);
        return turn;
    }

    /**
     * The budget gate of {@link #complete}, for a feature whose model call is made outside
     * {@link AiAssistPort} (ADR-030's route assistant, through {@code MeteredStopSequenceAdvisor}).
     * A refusal is metered as a {@code BUDGET_EXHAUSTED} row, exactly as {@link #complete} meters it.
     * Checks no switch: call {@link #availability} first.
     *
     * @throws AiBudgetExhaustedException when the company has spent its daily budget
     */
    public void requireBudget(CompanyScope scope, String feature) {
        AtomicLong held = inFlight.get(scope.companyId());
        checkBudget(scope, feature, held == null ? 0 : held.get());
    }

    /**
     * The budget check (NS-06): the company's spend today - every caller's, carriers' included - plus what
     * calls in flight on this instance have reserved, against the ceiling; and, for a carrier-portal caller,
     * its own carrier's spend against {@link #CARRIER_SHARE_PERCENT} of it.
     */
    private void checkBudget(CompanyScope scope, String feature, long reservedByOthers) {
        long budget = properties.dailyTokenBudget();
        if (budget <= 0) {
            return;
        }
        Instant since = startOfUtcDay();
        boolean exhausted = ledger.tokensSince(scope.companyId(), since) + reservedByOthers >= budget;
        if (!exhausted && scope.isCarrierScoped()) {
            long carrierBudget = budget * CARRIER_SHARE_PERCENT / 100;
            exhausted = ledger.carrierTokensSince(scope.companyId(), scope.carrierId(), since) >= carrierBudget;
        }
        if (exhausted) {
            record(scope, feature, port.model(), 0, 0, AiOutcome.BUDGET_EXHAUSTED, null);
            log.info("AI budget exhausted: company={} feature={}", scope.companyId(), feature);
            throw new AiBudgetExhaustedException();
        }
    }

    /** Releases a call's reservation once its ledger row is written. */
    private interface Reservation extends AutoCloseable {

        @Override
        void close();
    }

    /** Reserves first and checks after, so concurrent callers see each other's reservations. */
    private Reservation reserve(CompanyScope scope, String feature) {
        if (properties.dailyTokenBudget() <= 0) {
            return () -> { };
        }
        long amount = properties.maxOutputTokens() + INPUT_RESERVATION_TOKENS;
        AtomicLong held = inFlight.computeIfAbsent(scope.companyId(), id -> new AtomicLong());
        long reservedByOthers = held.addAndGet(amount) - amount;
        try {
            checkBudget(scope, feature, reservedByOthers);
        } catch (RuntimeException refused) {
            held.addAndGet(-amount);
            throw refused;
        }
        return () -> held.addAndGet(-amount);
    }

    private static int elapsedMs(long startedNanos) {
        return (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - startedNanos) / 1_000_000);
    }

    /**
     * Meters one model call made outside {@link AiAssistPort}, the row {@link #complete} would have
     * written for it. Never throws: metering does not break the answer.
     */
    public void recordCall(CompanyScope scope, String feature, String model, long inputTokens, long outputTokens,
            AiOutcome outcome, Integer durationMs) {
        record(scope, feature, model == null ? port.model() : model, inputTokens, outputTokens, outcome, durationMs);
        log.info("AI call: company={} feature={} outcome={} in={} out={} ms={}", scope.companyId(), feature, outcome,
                inputTokens, outputTokens, durationMs);
    }

    /** Forgets this company's cached answers (its switch changed). */
    void forget(UUID companyId) {
        cache.evictCompany(companyId);
    }

    private void record(CompanyScope scope, String feature, String model, long in, long out, AiOutcome outcome,
            Integer durationMs) {
        UUID companyId = scope.companyId();
        Counter.builder(CALLS_METRIC)
                .tag("feature", AiFeatures.isValid(feature) ? feature : "other")
                .tag("outcome", outcome.name().toLowerCase(java.util.Locale.ROOT))
                .register(meterRegistry).increment();
        try {
            UUID appUserId = actorProvider.current().map(AuditActor::appUserId).orElse(null);
            // A carrier-portal caller's row carries its carrier (V83): RLS lets a carrier transaction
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
