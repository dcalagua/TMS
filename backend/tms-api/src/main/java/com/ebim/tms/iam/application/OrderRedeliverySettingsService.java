package com.ebim.tms.iam.application;

import com.ebim.tms.iam.application.port.OrderRedeliverySettingsStorePort;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.settings.RedeliveryMode;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The redelivery mode of the selected company (V95, ADR-043): REOPEN or REDELIVERY_ORDER. */
@Service
public class OrderRedeliverySettingsService {

    /** What the settings screen reads and writes. */
    @DeclaredNullability
    public record OrderRedeliverySettingsView(RedeliveryMode redeliveryMode) {
    }

    private final OrderRedeliverySettingsStorePort settings;
    private final AuditActorProvider actors;
    private final AuditRecorder audit;

    public OrderRedeliverySettingsService(OrderRedeliverySettingsStorePort settings, AuditActorProvider actors,
            AuditRecorder audit) {
        this.settings = settings;
        this.actors = actors;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public OrderRedeliverySettingsView current(CompanyScope scope) {
        return new OrderRedeliverySettingsView(settings.redeliveryMode(scope.companyId()));
    }

    @Transactional
    public OrderRedeliverySettingsView update(CompanyScope scope, OrderRedeliverySettingsView request) {
        if (request == null || request.redeliveryMode() == null) {
            throw new InvalidRequestException("redeliveryMode is required: REOPEN or REDELIVERY_ORDER.");
        }
        RedeliveryMode before = settings.redeliveryMode(scope.companyId());
        settings.saveRedeliveryMode(scope.companyId(), request.redeliveryMode(), actors.writerAppUserId());
        if (before != request.redeliveryMode()) {
            audit.record(scope, AuditAggregateType.COMPANY, scope.companyId(), AuditAction.UPDATE,
                    Map.of("redeliveryMode", before + " -> " + request.redeliveryMode()));
        }
        return current(scope);
    }
}
