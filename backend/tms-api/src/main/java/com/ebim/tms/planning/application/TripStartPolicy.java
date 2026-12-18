package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.port.TripLoadCheckStorePort;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.settings.CompanySettingsPort;
import com.ebim.tms.shared.settings.DispatchConfirmationMode;
import com.ebim.tms.shared.settings.DriverAppSettingsPort;
import com.ebim.tms.shared.settings.LoadCheckMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The company-level reasons a driver may not start an upcoming trip (ADR-044), in one place, so the
 * portal's button and the start action can never disagree about them.
 *
 * <p>These are the rules that belong to the driver's start and to nobody else: the dispatch mode
 * (in {@code EXTERNAL_REQUIRED} only the warehouse/ERP dispatches), the company switch, a vehicle and a
 * driver on the trip, and the load check when the company requires it. The office's own dispatch checks
 * ({@link DispatchReadiness}: vehicle operable, licence, carrier owns the vehicle, availability, holds,
 * compliance) are applied by {@link TripExecutionService#startByDriver} when the driver taps - they read
 * the fleet's compliance file, which a carrier session never sees, and are therefore not evaluated on
 * every portal read.
 */
@Component
public class TripStartPolicy {

    /** The company requires the warehouse/ERP's dispatch confirmation (ADR-013 {@code EXTERNAL_REQUIRED}). */
    public static final String EXTERNAL_CONFIRMATION_REQUIRED = "EXTERNAL_CONFIRMATION_REQUIRED";
    /** {@code company_settings.driver_can_start_trip} is off. */
    public static final String DRIVER_START_DISABLED = "DRIVER_START_DISABLED";
    public static final String NO_VEHICLE = "NO_VEHICLE";
    public static final String NO_DRIVER = "NO_DRIVER";
    /** The company's load check is {@code REQUIRED} and the driver has not confirmed the load yet. */
    public static final String LOAD_CHECK_REQUIRED = "LOAD_CHECK_REQUIRED";

    private final CompanySettingsPort companySettings;
    private final DriverAppSettingsPort driverApp;
    private final TripLoadCheckStorePort loadChecks;

    public TripStartPolicy(CompanySettingsPort companySettings, DriverAppSettingsPort driverApp,
            TripLoadCheckStorePort loadChecks) {
        this.companySettings = companySettings;
        this.driverApp = driverApp;
        this.loadChecks = loadChecks;
    }

    /** What the company says, and what stands in the way of this trip. */
    public record Assessment(DispatchConfirmationMode dispatchMode, LoadCheckMode loadCheckMode, List<String> blockers) {

        public boolean allowed() {
            return blockers.isEmpty();
        }

        public PortalTripDetailView.TripStart toView() {
            return new PortalTripDetailView.TripStart(allowed(), blockers, dispatchMode.name(), loadCheckMode.name());
        }
    }

    public Assessment assess(CompanyScope scope, UUID tripId, UUID vehicleId, UUID driverId) {
        DispatchConfirmationMode mode = companySettings.settingsOf(scope.companyId()).dispatchConfirmationMode();
        LoadCheckMode loadCheck = driverApp.loadCheckMode(scope.companyId());
        List<String> blockers = new ArrayList<>();
        if (!mode.manualMayDispatch()) {
            blockers.add(EXTERNAL_CONFIRMATION_REQUIRED);
        }
        if (!driverApp.driverCanStartTrip(scope.companyId())) {
            blockers.add(DRIVER_START_DISABLED);
        }
        if (vehicleId == null) {
            blockers.add(NO_VEHICLE);
        }
        if (driverId == null) {
            blockers.add(NO_DRIVER);
        }
        if (loadCheck == LoadCheckMode.REQUIRED && loadChecks.forTrip(scope.companyId(), tripId).isEmpty()) {
            blockers.add(LOAD_CHECK_REQUIRED);
        }
        return new Assessment(mode, loadCheck, List.copyOf(blockers));
    }
}
