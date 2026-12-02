package com.ebim.tms.shared.settings;

import java.util.UUID;

/**
 * The redelivery mode of a company (migration V95, ADR-043), answered by {@code iam}, which owns
 * {@code tms.company_settings}. Its own port, like {@link DriverAppSettingsPort}, so {@code orders}
 * asks one question without the whole {@link CompanySettings} record.
 */
public interface OrderRedeliverySettingsPort {

    /** The company's mode; {@link RedeliveryMode#REOPEN} when it has no settings row. */
    RedeliveryMode redeliveryMode(UUID companyId);
}
