package com.ebim.tms.iam.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.settings.AccrualTrigger;
import com.ebim.tms.shared.settings.CompanySettings;
import com.ebim.tms.shared.settings.CostAllocationBasis;
import com.ebim.tms.shared.settings.DispatchConfirmationMode;
import com.ebim.tms.shared.settings.TrackingPlateDisplay;
import org.jspecify.annotations.Nullable;

/**
 * The operational defaults of one company, as its settings screen reads them (migration V34).
 *
 * <p>A view of its own rather than three more fields on {@link CompanyProfileView}, because the
 * two halves are governed differently: the profile is what the company <em>is</em> (its name, its
 * tax identifier, the zone its days are measured in) and this is what the product <em>does</em>
 * with new records. They are edited together and are worth reading apart.
 */
@DeclaredNullability
public record CompanySettingsView(
        String defaultCountry,
        String orderNumberPrefix,
        String shipmentNumberPrefix,
        DispatchConfirmationMode dispatchConfirmationMode,
        AccrualTrigger accrualTrigger,
        /** Null = the deployment default (V68). */
        @Nullable CostAllocationBasis costAllocationBasis,
        /** How a customer tracking link shows the plate: MASKED or HIDDEN (V74, ADR-029). */
        TrackingPlateDisplay trackingPlateDisplay) {

    public static CompanySettingsView from(CompanySettings settings) {
        return new CompanySettingsView(settings.defaultCountry(), settings.orderNumberPrefix(),
                settings.shipmentNumberPrefix(), settings.dispatchConfirmationMode(), settings.accrualTrigger(),
                settings.costAllocationBasis(), settings.trackingPlateDisplay());
    }
}
