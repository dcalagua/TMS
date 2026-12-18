package com.ebim.tms.iam.infrastructure;

import com.ebim.tms.iam.application.port.CashOnDeliverySettingsStorePort;
import com.ebim.tms.shared.settings.CashOnDeliverySettingsPort;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@code iam}'s implementation of {@link CashOnDeliverySettingsPort} (migration V98, ADR-046) and the one
 * write of the two switches. Kept apart from {@link CompanyAdministrationRepository}, as
 * {@link JdbcOrderRedeliverySettingsAdapter} is, so the settings screen's upsert is not widened.
 */
@Repository
public class JdbcCashOnDeliverySettingsAdapter implements CashOnDeliverySettingsStorePort {

    private final JdbcClient jdbc;

    public JdbcCashOnDeliverySettingsAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public CashOnDeliverySettings cashOnDeliverySettings(UUID companyId) {
        return jdbc.sql("""
                SELECT cod_collect_on_failed_delivery, cod_collect_without_delivery
                  FROM tms.company_settings
                 WHERE company_id = :companyId
                """)
                .param("companyId", companyId)
                .query((rs, n) -> new CashOnDeliverySettings(rs.getBoolean("cod_collect_on_failed_delivery"),
                        rs.getBoolean("cod_collect_without_delivery")))
                .optional()
                .orElse(CashOnDeliverySettings.OFF);
    }

    /** Insert-or-update (V34 section 4: the row may not exist yet); an insert takes the other defaults. */
    @Override
    public void save(UUID companyId, CashOnDeliverySettings settings, UUID actorId) {
        jdbc.sql("""
                INSERT INTO tms.company_settings (company_id, cod_collect_on_failed_delivery,
                                                  cod_collect_without_delivery, created_by, updated_by)
                VALUES (:companyId, :onFailed, :withoutDelivery, :actorId, :actorId)
                ON CONFLICT (company_id) DO UPDATE
                   SET cod_collect_on_failed_delivery = EXCLUDED.cod_collect_on_failed_delivery,
                       cod_collect_without_delivery = EXCLUDED.cod_collect_without_delivery,
                       updated_by = EXCLUDED.updated_by
                """)
                .param("companyId", companyId)
                .param("onFailed", settings.collectOnFailedDelivery())
                .param("withoutDelivery", settings.collectWithoutDelivery())
                .param("actorId", actorId)
                .update();
    }
}
