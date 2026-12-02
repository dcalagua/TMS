package com.ebim.tms.shared.settings;

import java.util.UUID;

/**
 * The company's cash-on-delivery switches (migration V98, ADR-046), answered by {@code iam}, which owns
 * {@code tms.company_settings}. Its own port, like {@link OrderRedeliverySettingsPort}, so {@code planning}
 * asks one question without the whole {@link CompanySettings} record.
 */
public interface CashOnDeliverySettingsPort {

    /** Both switches; both off when the company has no settings row. */
    CashOnDeliverySettings cashOnDeliverySettings(UUID companyId);

    /**
     * @param collectOnFailedDelivery a collection may be recorded when the order's delivery FAILED
     * @param collectWithoutDelivery collection tasks (a debt collected at a stop without a delivery)
     */
    record CashOnDeliverySettings(boolean collectOnFailedDelivery, boolean collectWithoutDelivery) {

        public static final CashOnDeliverySettings OFF = new CashOnDeliverySettings(false, false);
    }
}
