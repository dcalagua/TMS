package com.ebim.tms.intelligence.infrastructure;

import com.ebim.tms.intelligence.application.hub.AiHubSettings;
import com.ebim.tms.intelligence.application.hub.AiValueAssumptions;
import com.ebim.tms.intelligence.application.port.AiHubSettingsStore;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * {@code tms.company_settings.ai_value_assumptions} / {@code ai_proactive_alerts} (V90). Every
 * statement names the company; RLS (ADR-005) is the second line. Insert-or-update, because the
 * settings row may not exist yet (V34 section 4).
 */
@Component
public class JdbcAiHubSettingsStore implements AiHubSettingsStore {

    private static final Logger log = LoggerFactory.getLogger(JdbcAiHubSettingsStore.class);

    private static final String READ_SQL = """
            SELECT ai_proactive_alerts, ai_value_assumptions::text AS assumptions
              FROM tms.company_settings WHERE company_id = ?
            """;

    private static final String UPSERT_SQL = """
            INSERT INTO tms.company_settings (company_id, ai_proactive_alerts, ai_value_assumptions, created_by,
                                              updated_by)
            VALUES (?, ?, CAST(? AS jsonb), ?, ?)
            ON CONFLICT (company_id) DO UPDATE
               SET ai_proactive_alerts = EXCLUDED.ai_proactive_alerts,
                   ai_value_assumptions = EXCLUDED.ai_value_assumptions,
                   updated_by = EXCLUDED.updated_by,
                   updated_at = now()
            """;

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public JdbcAiHubSettingsStore(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public AiHubSettings load(UUID companyId) {
        List<AiHubSettings> rows = jdbc.query(READ_SQL, (rs, rowNum) -> {
            boolean proactive = rs.getBoolean("ai_proactive_alerts");
            return new AiHubSettings(proactive, read(rs.getString("assumptions")));
        }, companyId);
        return rows.isEmpty() ? AiHubSettings.defaults() : rows.get(0);
    }

    @Override
    public void save(UUID companyId, AiHubSettings settings, UUID actorId) {
        jdbc.update(UPSERT_SQL, companyId, settings.proactiveAlerts(),
                objectMapper.writeValueAsString(settings.assumptions()), actorId, actorId);
    }

    private AiValueAssumptions read(String json) {
        if (json == null || json.isBlank()) {
            return AiValueAssumptions.defaults();
        }
        try {
            AiValueAssumptions stored = objectMapper.readValue(json, AiValueAssumptions.class);
            return stored == null ? AiValueAssumptions.defaults() : stored;
        } catch (RuntimeException unreadable) {
            // An object the code cannot read is the defaults, labelled as such on screen - never a failure.
            log.warn("A company's AI value assumptions could not be read ({}); defaults apply",
                    unreadable.getClass().getSimpleName());
            return AiValueAssumptions.defaults();
        }
    }
}
