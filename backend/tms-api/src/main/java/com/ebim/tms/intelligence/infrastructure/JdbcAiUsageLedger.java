package com.ebim.tms.intelligence.infrastructure;

import com.ebim.tms.intelligence.application.port.AiUsageLedger;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.CompanyScopedAuthentication;
import com.ebim.tms.shared.security.SystemJobAuthentication;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@code tms.ai_usage} (V77). Every statement names the company - RLS (ADR-005) is the second line,
 * not the first. Append-only: {@code tms_app} holds SELECT and INSERT on the table and nothing else.
 *
 * <h2>The budget is the company's, whoever asks (security review 2026-11-30, NS-06)</h2>
 *
 * <p>V83 lets a carrier transaction read only its own carrier's rows. Summed from inside that transaction,
 * the daily budget would count one carrier's spend against the company ceiling: every carrier would get
 * the whole budget again, and the office's spend would be invisible to it. So when the caller is
 * carrier-scoped, the sum alone runs on a connection of its own bound to the company and no carrier - one
 * aggregate, no row leaves it - and the write keeps the caller's carrier as V83 requires.
 */
@Component
public class JdbcAiUsageLedger implements AiUsageLedger {

    private static final String TOKENS_SINCE_SQL = """
            SELECT COALESCE(SUM(input_tokens + output_tokens), 0)
              FROM tms.ai_usage
             WHERE company_id = ? AND created_at >= ?
            """;

    private static final String CARRIER_TOKENS_SINCE_SQL = """
            SELECT COALESCE(SUM(input_tokens + output_tokens), 0)
              FROM tms.ai_usage
             WHERE company_id = ? AND carrier_id = ? AND created_at >= ?
            """;

    private static final String INSERT_SQL = """
            INSERT INTO tms.ai_usage (company_id, feature, model, input_tokens, output_tokens, outcome,
                                      app_user_id, duration_ms, carrier_id)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    static final String BUDGET_READ_LABEL = "ai-budget-read";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate ownReadOnlyTransaction;

    public JdbcAiUsageLedger(JdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.ownReadOnlyTransaction = new TransactionTemplate(transactionManager);
        this.ownReadOnlyTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.ownReadOnlyTransaction.setReadOnly(true);
    }

    @Override
    public long tokensSince(UUID companyId, Instant since) {
        Optional<CompanyScope> carrierScope = currentCarrierScope().filter(scope -> scope.companyId().equals(companyId));
        if (carrierScope.isEmpty()) {
            return sum(companyId, since);
        }
        CompanyScope scope = carrierScope.get();
        // The same company, no carrier and no permission: this context exists for one aggregate statement.
        CompanyScope companyOnly = new CompanyScope(scope.companyId(), scope.companyCode(), scope.companyName(),
                scope.timeZone(), scope.organizationId(), scope.organizationCode(), scope.organizationName(),
                Set.of());
        Long total = SystemJobAuthentication.runAs(companyOnly, BUDGET_READ_LABEL,
                () -> ownReadOnlyTransaction.execute(status -> sum(companyId, since)));
        return total == null ? 0 : total;
    }

    @Override
    public long carrierTokensSince(UUID companyId, UUID carrierId, Instant since) {
        Long tokens = jdbc.queryForObject(CARRIER_TOKENS_SINCE_SQL, Long.class, companyId, carrierId,
                Timestamp.from(since));
        return tokens == null ? 0 : tokens;
    }

    private long sum(UUID companyId, Instant since) {
        Long tokens = jdbc.queryForObject(TOKENS_SINCE_SQL, Long.class, companyId, Timestamp.from(since));
        return tokens == null ? 0 : tokens;
    }

    private static Optional<CompanyScope> currentCarrierScope() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof CompanyScopedAuthentication scoped) {
            return scoped.companyScope().filter(CompanyScope::isCarrierScoped);
        }
        return Optional.empty();
    }

    @Override
    public void record(Entry entry) {
        String model = entry.model() == null || entry.model().isBlank() ? "unknown"
                : entry.model().substring(0, Math.min(100, entry.model().length()));
        jdbc.update(INSERT_SQL, entry.companyId(), entry.feature(), model, Math.max(0, entry.inputTokens()),
                Math.max(0, entry.outputTokens()), entry.outcome().name(), entry.appUserId(), entry.durationMs(),
                entry.carrierId());
    }
}
