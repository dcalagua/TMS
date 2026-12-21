package com.ebim.tms.iam.application;

import com.ebim.tms.iam.application.port.CashOnDeliverySettingsStorePort;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.settings.CashOnDeliverySettingsPort.CashOnDeliverySettings;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The cash-on-delivery switches of the selected company (V98, ADR-046): collecting on a failed delivery,
 * and collection tasks without a delivery. Both off by default.
 */
@Service
public class CashOnDeliverySettingsService {

    /** What the settings screen reads and writes. */
    @DeclaredNullability
    public record CashOnDeliverySettingsView(Boolean collectOnFailedDelivery, Boolean collectWithoutDelivery) {
    }

    private final CashOnDeliverySettingsStorePort settings;
    private final AuditActorProvider actors;
    private final AuditRecorder audit;

    public CashOnDeliverySettingsService(CashOnDeliverySettingsStorePort settings, AuditActorProvider actors,
            AuditRecorder audit) {
        this.settings = settings;
        this.actors = actors;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public CashOnDeliverySettingsView current(CompanyScope scope) {
        CashOnDeliverySettings current = settings.cashOnDeliverySettings(scope.companyId());
        return new CashOnDeliverySettingsView(current.collectOnFailedDelivery(), current.collectWithoutDelivery());
    }

    @Transactional
    public CashOnDeliverySettingsView update(CompanyScope scope, CashOnDeliverySettingsView request) {
        if (request == null || request.collectOnFailedDelivery() == null || request.collectWithoutDelivery() == null) {
            throw new InvalidRequestException("collectOnFailedDelivery and collectWithoutDelivery are required.");
        }
        CashOnDeliverySettings before = settings.cashOnDeliverySettings(scope.companyId());
        CashOnDeliverySettings after = new CashOnDeliverySettings(request.collectOnFailedDelivery(),
                request.collectWithoutDelivery());
        settings.save(scope.companyId(), after, actors.writerAppUserId());
        if (!before.equals(after)) {
            Map<String, Object> detail = new LinkedHashMap<>();
            if (before.collectOnFailedDelivery() != after.collectOnFailedDelivery()) {
                detail.put("codCollectOnFailedDelivery",
                        before.collectOnFailedDelivery() + " -> " + after.collectOnFailedDelivery());
            }
            if (before.collectWithoutDelivery() != after.collectWithoutDelivery()) {
                detail.put("codCollectWithoutDelivery",
                        before.collectWithoutDelivery() + " -> " + after.collectWithoutDelivery());
            }
            audit.record(scope, AuditAggregateType.COMPANY, scope.companyId(), AuditAction.UPDATE, detail);
        }
        return current(scope);
    }
}
