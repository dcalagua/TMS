package com.ebim.tms.iam.application;

import com.ebim.tms.iam.infrastructure.JdbcDriverAppSettingsAdapter;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.settings.LoadCheckMode;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The driver-app settings of the selected company (V82): today, the load check mode. */
@Service
public class DriverAppSettingsService {

    /** What the settings screen reads and writes. */
    public record DriverAppSettingsView(LoadCheckMode loadCheckMode) {
    }

    private final JdbcDriverAppSettingsAdapter settings;
    private final AuditActorProvider actors;
    private final AuditRecorder audit;

    public DriverAppSettingsService(JdbcDriverAppSettingsAdapter settings, AuditActorProvider actors,
            AuditRecorder audit) {
        this.settings = settings;
        this.actors = actors;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public DriverAppSettingsView current(CompanyScope scope) {
        return new DriverAppSettingsView(settings.loadCheckMode(scope.companyId()));
    }

    @Transactional
    public DriverAppSettingsView update(CompanyScope scope, DriverAppSettingsView request) {
        if (request == null || request.loadCheckMode() == null) {
            throw new InvalidRequestException("loadCheckMode is required: OFF, OPTIONAL or REQUIRED.");
        }
        LoadCheckMode before = settings.loadCheckMode(scope.companyId());
        settings.saveLoadCheckMode(scope.companyId(), request.loadCheckMode(), actors.writerAppUserId());
        if (before != request.loadCheckMode()) {
            audit.record(scope, AuditAggregateType.COMPANY, scope.companyId(), AuditAction.UPDATE,
                    Map.of("loadCheckMode", before + " -> " + request.loadCheckMode()));
        }
        return current(scope);
    }
}
