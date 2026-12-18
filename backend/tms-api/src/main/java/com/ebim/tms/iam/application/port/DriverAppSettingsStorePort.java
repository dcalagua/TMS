package com.ebim.tms.iam.application.port;

import com.ebim.tms.shared.settings.DriverAppSettingsPort;
import com.ebim.tms.shared.settings.DriverStopReorderMode;
import com.ebim.tms.shared.settings.LoadCheckMode;
import java.util.UUID;

/**
 * The driver-app settings as the settings screen needs them (V82, ADR-044, ADR-045): the shared reads every
 * module asks, plus the writes, which only {@code iam} makes. Implemented by {@code JdbcDriverAppSettingsAdapter}.
 */
public interface DriverAppSettingsStorePort extends DriverAppSettingsPort {

    /** Insert-or-update (V34 section 4: the row may not exist yet); an insert takes every other column's default. */
    void saveLoadCheckMode(UUID companyId, LoadCheckMode mode, UUID actorId);

    /** As {@link #saveLoadCheckMode}, for {@code driver_can_start_trip} (ADR-044). */
    void saveDriverCanStartTrip(UUID companyId, boolean allowed, UUID actorId);

    /** As {@link #saveLoadCheckMode}, for {@code driver_stop_reorder} (ADR-045). */
    void saveDriverStopReorder(UUID companyId, DriverStopReorderMode mode, UUID actorId);
}
