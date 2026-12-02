package com.ebim.tms.shared.settings;

import java.util.UUID;

/**
 * The driver-app settings of a company (migration V82), answered by {@code iam}, which owns
 * {@code tms.company_settings}. Its own port rather than another component of
 * {@link CompanySettings}, so the planning module asks one question without the whole record and the
 * record's many constructors stay untouched.
 */
public interface DriverAppSettingsPort {

    /** The company's load check mode; {@link LoadCheckMode#OPTIONAL} when it has no settings row. */
    LoadCheckMode loadCheckMode(UUID companyId);

    /**
     * Whether the company lets its drivers start (dispatch) a trip from the portal or the app (ADR-044,
     * {@code company_settings.driver_can_start_trip}); {@code true} when it has no settings row.
     */
    default boolean driverCanStartTrip(UUID companyId) {
        return true;
    }

    /**
     * Whether the company lets its drivers reorder the pending stops of a trip on the road (ADR-045,
     * {@code company_settings.driver_stop_reorder}); {@link DriverStopReorderMode#FREE} when it has no
     * settings row.
     */
    default DriverStopReorderMode driverStopReorder(UUID companyId) {
        return DriverStopReorderMode.FREE;
    }
}
