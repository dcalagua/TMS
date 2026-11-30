package com.ebim.tms.intelligence.infrastructure;

import com.ebim.tms.intelligence.application.AiUsageLedger;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * {@code tms.ai_usage} (V77). Every statement names the company - RLS (ADR-005) is the second line,
 * not the first. Append-only: {@code tms_app} holds SELECT and INSERT on the table and nothing else.
 */
@Component
public class JdbcAiUsageLedger implements AiUsageLedger {

    private static final String TOKENS_SINCE_SQL = """
            SELECT COALESCE(SUM(input_tokens + output_tokens), 0)
              FROM tms.ai_usage
             WHERE company_id = ? AND created_at >= ?
            """;

    private static final String INSERT_SQL = """
            INSERT INTO tms.ai_usage (company_id, feature, model, input_tokens, output_tokens, outcome,
                                      app_user_id, duration_ms, carrier_id)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private final JdbcTemplate jdbc;

    public JdbcAiUsageLedger(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public long tokensSince(UUID companyId, Instant since) {
        Long tokens = jdbc.queryForObject(TOKENS_SINCE_SQL, Long.class, companyId, Timestamp.from(since));
        return tokens == null ? 0 : tokens;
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
