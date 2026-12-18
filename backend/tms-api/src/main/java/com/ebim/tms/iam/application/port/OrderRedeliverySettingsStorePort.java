package com.ebim.tms.iam.application.port;

import com.ebim.tms.shared.settings.OrderRedeliverySettingsPort;
import com.ebim.tms.shared.settings.RedeliveryMode;
import java.util.UUID;

/**
 * The redelivery mode as the settings screen needs it (V95, ADR-043): the shared read every module asks, plus the
 * one write, which only {@code iam} makes. Implemented by {@code JdbcOrderRedeliverySettingsAdapter}.
 */
public interface OrderRedeliverySettingsStorePort extends OrderRedeliverySettingsPort {

    /** Insert-or-update (V34 section 4: the row may not exist yet); an insert takes the other defaults. */
    void saveRedeliveryMode(UUID companyId, RedeliveryMode mode, UUID actorId);
}
