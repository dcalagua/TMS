package com.ebim.tms.iam.application;

import com.ebim.tms.iam.application.port.DriverAppSettingsStorePort;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.settings.DriverStopReorderMode;
import com.ebim.tms.shared.settings.LoadCheckMode;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The driver-app settings of the selected company: the load check mode (V82), whether drivers may start
 * their trips (ADR-044) and whether they may reorder their pending stops (ADR-045).
 */
@Service
public class DriverAppSettingsService {

    /** What the settings screen reads: every setting has a value. */
    @DeclaredNullability
    public record DriverAppSettingsView(LoadCheckMode loadCheckMode, boolean driverCanStartTrip,
            DriverStopReorderMode driverStopReorder) {
    }

    /** What it writes: {@code loadCheckMode} is required; another setting left out keeps its value. */
    public record DriverAppSettingsRequest(LoadCheckMode loadCheckMode, Boolean driverCanStartTrip,
            DriverStopReorderMode driverStopReorder) {
    }

    private final DriverAppSettingsStorePort settings;
    private final AuditActorProvider actors;
    private final AuditRecorder audit;

    public DriverAppSettingsService(DriverAppSettingsStorePort settings, AuditActorProvider actors,
            AuditRecorder audit) {
        this.settings = settings;
        this.actors = actors;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public DriverAppSettingsView current(CompanyScope scope) {
        return new DriverAppSettingsView(settings.loadCheckMode(scope.companyId()),
                settings.driverCanStartTrip(scope.companyId()), settings.driverStopReorder(scope.companyId()));
    }

    @Transactional
    public DriverAppSettingsView update(CompanyScope scope, DriverAppSettingsRequest request) {
        if (request == null || request.loadCheckMode() == null) {
            throw new InvalidRequestException("loadCheckMode is required: OFF, OPTIONAL or REQUIRED.");
        }
        LoadCheckMode before = settings.loadCheckMode(scope.companyId());
        boolean startBefore = settings.driverCanStartTrip(scope.companyId());
        settings.saveLoadCheckMode(scope.companyId(), request.loadCheckMode(), actors.writerAppUserId());
        // Optional on the request: a client that predates ADR-044 keeps the current value.
        boolean startAfter = request.driverCanStartTrip() == null ? startBefore : request.driverCanStartTrip();
        if (startAfter != startBefore) {
            settings.saveDriverCanStartTrip(scope.companyId(), startAfter, actors.writerAppUserId());
        }
        // ADR-045: optional too; absent keeps the current mode.
        DriverStopReorderMode reorderBefore = settings.driverStopReorder(scope.companyId());
        DriverStopReorderMode reorderAfter = request.driverStopReorder() == null ? reorderBefore
                : request.driverStopReorder();
        if (reorderAfter != reorderBefore) {
            settings.saveDriverStopReorder(scope.companyId(), reorderAfter, actors.writerAppUserId());
        }
        Map<String, Object> changes = new java.util.LinkedHashMap<>();
        if (reorderAfter != reorderBefore) {
            changes.put("driverStopReorder", reorderBefore + " -> " + reorderAfter);
        }
        if (before != request.loadCheckMode()) {
            changes.put("loadCheckMode", before + " -> " + request.loadCheckMode());
        }
        if (startAfter != startBefore) {
            changes.put("driverCanStartTrip", startBefore + " -> " + startAfter);
        }
        if (!changes.isEmpty()) {
            audit.record(scope, AuditAggregateType.COMPANY, scope.companyId(), AuditAction.UPDATE, changes);
        }
        return current(scope);
    }
}
