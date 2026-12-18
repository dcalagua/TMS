package com.ebim.tms.iam.infrastructure;

import com.ebim.tms.iam.application.port.OrderRedeliverySettingsStorePort;
import com.ebim.tms.shared.settings.OrderRedeliverySettingsPort;
import com.ebim.tms.shared.settings.RedeliveryMode;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@code iam}'s implementation of {@link OrderRedeliverySettingsPort} (migration V95, ADR-043) and the
 * one write of {@code tms.company_settings.redelivery_mode}. Kept apart from
 * {@link CompanyAdministrationRepository}, as {@link JdbcDriverAppSettingsAdapter} is, so the settings
 * screen's upsert is not widened for one flag.
 */
@Repository
public class JdbcOrderRedeliverySettingsAdapter implements OrderRedeliverySettingsStorePort {

    private final JdbcClient jdbc;

    public JdbcOrderRedeliverySettingsAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public RedeliveryMode redeliveryMode(UUID companyId) {
        return jdbc.sql("SELECT redelivery_mode FROM tms.company_settings WHERE company_id = :companyId")
                .param("companyId", companyId)
                .query(String.class)
                .optional()
                .map(RedeliveryMode::of)
                .orElse(RedeliveryMode.REOPEN);
    }

    /** Insert-or-update (V34 section 4: the row may not exist yet); an insert takes the other defaults. */
    @Override
    public void saveRedeliveryMode(UUID companyId, RedeliveryMode mode, UUID actorId) {
        jdbc.sql("""
                INSERT INTO tms.company_settings (company_id, redelivery_mode, created_by, updated_by)
                VALUES (:companyId, :mode, :actorId, :actorId)
                ON CONFLICT (company_id) DO UPDATE
                   SET redelivery_mode = EXCLUDED.redelivery_mode,
                       updated_by = EXCLUDED.updated_by
                """)
                .param("companyId", companyId).param("mode", mode.name()).param("actorId", actorId)
                .update();
    }
}
