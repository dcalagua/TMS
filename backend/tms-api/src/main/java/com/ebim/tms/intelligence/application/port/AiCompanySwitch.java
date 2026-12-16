package com.ebim.tms.intelligence.application.port;

import java.util.UUID;

/** {@code tms.company_settings.ai_enabled} (V77): the per-company half of the AI switch. */
public interface AiCompanySwitch {

    /** False when the company has no settings row: a missing decision is a "no". */
    boolean isEnabled(UUID companyId);

    void setEnabled(UUID companyId, boolean enabled, UUID actorId);
}
