package com.ebim.tms.intelligence.infrastructure;

import com.ebim.tms.intelligence.application.port.AiUsageStatistics;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Aggregates over {@code tms.ai_usage} (V77). Every statement names the company - RLS (ADR-005, and
 * V83's carrier policy) is the second line. Counts and token sums only: the table has no text.
 */
@Component
public class JdbcAiUsageStatistics implements AiUsageStatistics {

    private static final String BY_FEATURE_SQL = """
            SELECT feature, count(*) AS calls, count(*) FILTER (WHERE outcome = 'OK') AS ok_calls,
                   coalesce(sum(input_tokens), 0) AS input_tokens, coalesce(sum(output_tokens), 0) AS output_tokens,
                   max(created_at) AS last_used_at
              FROM tms.ai_usage
             WHERE company_id = ? AND created_at >= ?
             GROUP BY feature
             ORDER BY feature
            """;

    private static final String LAST_USE_SQL = """
            SELECT feature, 0 AS calls, 0 AS ok_calls, 0 AS input_tokens, 0 AS output_tokens,
                   max(created_at) AS last_used_at
              FROM tms.ai_usage
             WHERE company_id = ?
             GROUP BY feature
             ORDER BY feature
            """;

    private static final String BY_DAY_SQL = """
            SELECT (created_at AT TIME ZONE ?)::date AS day, feature, count(*) AS calls,
                   count(*) FILTER (WHERE outcome = 'OK') AS ok_calls,
                   coalesce(sum(input_tokens + output_tokens), 0) AS tokens
              FROM tms.ai_usage
             WHERE company_id = ? AND created_at >= ? AND created_at < ?
             GROUP BY 1, feature
             ORDER BY 1, feature
            """;

    private final JdbcTemplate jdbc;

    public JdbcAiUsageStatistics(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<FeatureUsage> byFeatureSince(UUID companyId, Instant since) {
        return jdbc.query(BY_FEATURE_SQL, JdbcAiUsageStatistics::featureUsage, companyId, Timestamp.from(since));
    }

    @Override
    public List<FeatureUsage> lastUse(UUID companyId) {
        return jdbc.query(LAST_USE_SQL, JdbcAiUsageStatistics::featureUsage, companyId);
    }

    @Override
    public List<DailyUsage> byDay(UUID companyId, LocalDate from, LocalDate to, ZoneId zone) {
        Timestamp start = Timestamp.from(from.atStartOfDay(zone).toInstant());
        Timestamp end = Timestamp.from(to.plusDays(1).atStartOfDay(zone).toInstant());
        return jdbc.query(BY_DAY_SQL, (rs, rowNum) -> new DailyUsage(rs.getObject("day", LocalDate.class),
                rs.getString("feature"), rs.getLong("calls"), rs.getLong("ok_calls"), rs.getLong("tokens")),
                zone.getId(), companyId, start, end);
    }

    private static FeatureUsage featureUsage(ResultSet rs, int rowNum) throws SQLException {
        Timestamp last = rs.getTimestamp("last_used_at");
        return new FeatureUsage(rs.getString("feature"), rs.getLong("calls"), rs.getLong("ok_calls"),
                rs.getLong("input_tokens"), rs.getLong("output_tokens"), last == null ? null : last.toInstant());
    }
}
