package com.ebim.tms.intelligence.application;

import com.ebim.tms.intelligence.application.port.AiAssistPort;
import com.ebim.tms.intelligence.application.port.AiCompanySwitch;
import com.ebim.tms.intelligence.domain.AiAvailability;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.security.CompanyScope;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The company's AI switch. Saved apart from the company profile form, with its own permission
 * ({@code intelligence.settings:manage}): turning AI on sends company facts to an external provider
 * and spends money, which is not the same decision as renaming the company.
 */
@Service
public class AiSettingsService {

    private final AiAssistant assistant;
    private final AiCompanySwitch companySwitch;
    private final AiAssistPort port;
    private final AuditRecorder auditRecorder;
    private final AuditActorProvider actorProvider;

    public AiSettingsService(AiAssistant assistant, AiCompanySwitch companySwitch, AiAssistPort port,
            AuditRecorder auditRecorder, AuditActorProvider actorProvider) {
        this.assistant = assistant;
        this.companySwitch = companySwitch;
        this.port = port;
        this.auditRecorder = auditRecorder;
        this.actorProvider = actorProvider;
    }

    @Transactional(readOnly = true)
    public AiSettingsView view(CompanyScope scope) {
        boolean installation = port.availability() != AiAvailability.INSTALLATION_DISABLED;
        return new AiSettingsView(assistant.availability(scope), installation,
                companySwitch.isEnabled(scope.companyId()), installation ? assistant.model() : null,
                assistant.dailyTokenBudget(), assistant.tokensUsedToday(scope));
    }

    @Transactional
    public AiSettingsView update(CompanyScope scope, AiSettingsRequest request) {
        UUID actorId = actorProvider.requireAppUserId();
        boolean before = companySwitch.isEnabled(scope.companyId());
        boolean after = Boolean.TRUE.equals(request.aiEnabled());
        if (before != after) {
            companySwitch.setEnabled(scope.companyId(), after, actorId);
            Map<String, Object> changes = new LinkedHashMap<>();
            changes.put("aiEnabledFrom", before);
            changes.put("aiEnabled", after);
            auditRecorder.record(scope, AuditAggregateType.COMPANY, scope.companyId(), AuditAction.UPDATE, changes);
            assistant.forget(scope.companyId());
        }
        return view(scope);
    }
}
