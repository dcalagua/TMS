package com.ebim.tms.intelligence.infrastructure;

import com.ebim.tms.intelligence.application.port.AiCompanySwitch;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * {@code tms.company_settings.ai_enabled} (V77), read and written on its own so the company profile
 * form - whose upsert names its columns and leaves this one alone - and this switch cannot overwrite
 * each other.
 */
@Component
public class JdbcAiCompanySwitch implements AiCompanySwitch {

    private static final String READ_SQL = """
            SELECT ai_enabled FROM tms.company_settings WHERE company_id = ?
            """;

    /** Insert-or-update: the settings row may not exist yet (V34 section 4). */
    private static final String UPSERT_SQL = """
            INSERT INTO tms.company_settings (company_id, ai_enabled, created_by, updated_by)
            VALUES (?, ?, ?, ?)
            ON CONFLICT (company_id) DO UPDATE
               SET ai_enabled = EXCLUDED.ai_enabled,
                   updated_by = EXCLUDED.updated_by,
                   updated_at = now()
            """;

    private final JdbcTemplate jdbc;

    public JdbcAiCompanySwitch(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean isEnabled(UUID companyId) {
        List<Boolean> rows = jdbc.queryForList(READ_SQL, Boolean.class, companyId);
        return !rows.isEmpty() && Boolean.TRUE.equals(rows.get(0));
    }

    @Override
    public void setEnabled(UUID companyId, boolean enabled, UUID actorId) {
        jdbc.update(UPSERT_SQL, companyId, enabled, actorId, actorId);
    }
}
