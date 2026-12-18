package com.ebim.tms.iam.infrastructure;

import com.ebim.tms.iam.application.port.DriverAppSettingsStorePort;
import com.ebim.tms.shared.settings.DriverAppSettingsPort;
import com.ebim.tms.shared.settings.DriverStopReorderMode;
import com.ebim.tms.shared.settings.LoadCheckMode;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@code iam}'s implementation of {@link DriverAppSettingsPort} (migration V82) and the one write of
 * {@code tms.company_settings.load_check_mode} and (ADR-044) {@code driver_can_start_trip}. Kept apart from {@link CompanyAdministrationRepository}
 * so the settings screen's upsert, which names every other column, is not widened for one flag.
 */
@Repository
public class JdbcDriverAppSettingsAdapter implements DriverAppSettingsStorePort {

    private final JdbcClient jdbc;

    public JdbcDriverAppSettingsAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public LoadCheckMode loadCheckMode(UUID companyId) {
        return jdbc.sql("SELECT load_check_mode FROM tms.company_settings WHERE company_id = :companyId")
                .param("companyId", companyId)
                .query(String.class)
                .optional()
                .map(LoadCheckMode::of)
                .orElse(LoadCheckMode.OPTIONAL);
    }

    @Override
    public boolean driverCanStartTrip(UUID companyId) {
        return jdbc.sql("SELECT driver_can_start_trip FROM tms.company_settings WHERE company_id = :companyId")
                .param("companyId", companyId)
                .query(Boolean.class)
                .optional()
                .orElse(Boolean.TRUE);
    }

    @Override
    public DriverStopReorderMode driverStopReorder(UUID companyId) {
        return jdbc.sql("SELECT driver_stop_reorder FROM tms.company_settings WHERE company_id = :companyId")
                .param("companyId", companyId)
                .query(String.class)
                .optional()
                .map(DriverStopReorderMode::of)
                .orElse(DriverStopReorderMode.FREE);
    }

    /** As {@link #saveLoadCheckMode}, for {@code driver_stop_reorder} (ADR-045). */
    @Override
    public void saveDriverStopReorder(UUID companyId, DriverStopReorderMode mode, UUID actorId) {
        jdbc.sql("""
                INSERT INTO tms.company_settings (company_id, driver_stop_reorder, created_by, updated_by)
                VALUES (:companyId, :mode, :actorId, :actorId)
                ON CONFLICT (company_id) DO UPDATE
                   SET driver_stop_reorder = EXCLUDED.driver_stop_reorder,
                       updated_by = EXCLUDED.updated_by
                """)
                .param("companyId", companyId).param("mode", mode.name()).param("actorId", actorId)
                .update();
    }

    /** As {@link #saveLoadCheckMode}, for {@code driver_can_start_trip} (ADR-044). */
    @Override
    public void saveDriverCanStartTrip(UUID companyId, boolean allowed, UUID actorId) {
        jdbc.sql("""
                INSERT INTO tms.company_settings (company_id, driver_can_start_trip, created_by, updated_by)
                VALUES (:companyId, :allowed, :actorId, :actorId)
                ON CONFLICT (company_id) DO UPDATE
                   SET driver_can_start_trip = EXCLUDED.driver_can_start_trip,
                       updated_by = EXCLUDED.updated_by
                """)
                .param("companyId", companyId).param("allowed", allowed).param("actorId", actorId)
                .update();
    }

    /**
     * Insert-or-update, like the settings screen's own upsert (V34 section 4: the row may not exist
     * yet). An insert takes every other column's default.
     */
    @Override
    public void saveLoadCheckMode(UUID companyId, LoadCheckMode mode, UUID actorId) {
        jdbc.sql("""
                INSERT INTO tms.company_settings (company_id, load_check_mode, created_by, updated_by)
                VALUES (:companyId, :mode, :actorId, :actorId)
                ON CONFLICT (company_id) DO UPDATE
                   SET load_check_mode = EXCLUDED.load_check_mode,
                       updated_by = EXCLUDED.updated_by
                """)
                .param("companyId", companyId).param("mode", mode.name()).param("actorId", actorId)
                .update();
    }
}
