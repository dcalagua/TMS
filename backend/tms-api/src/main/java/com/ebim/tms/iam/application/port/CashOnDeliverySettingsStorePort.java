package com.ebim.tms.iam.application.port;

import com.ebim.tms.shared.settings.CashOnDeliverySettingsPort;
import java.util.UUID;

/**
 * The cash-on-delivery switches as the settings screen needs them (ADR-046): the shared read every module asks,
 * plus the one write, which only {@code iam} makes. Implemented by {@code JdbcCashOnDeliverySettingsAdapter}.
 */
public interface CashOnDeliverySettingsStorePort extends CashOnDeliverySettingsPort {

    /** Insert-or-update (V34 section 4: the row may not exist yet); an insert takes the other defaults. */
    void save(UUID companyId, CashOnDeliverySettings settings, UUID actorId);
}
