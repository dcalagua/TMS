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
}
