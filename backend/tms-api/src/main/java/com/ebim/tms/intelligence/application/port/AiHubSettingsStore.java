package com.ebim.tms.intelligence.application.port;

import com.ebim.tms.intelligence.application.hub.AiHubSettings;
import java.util.UUID;

/**
 * {@code tms.company_settings.ai_value_assumptions} and {@code ai_proactive_alerts} (V90), read and
 * written on their own so the company profile form - whose upsert names its columns - and the hub
 * cannot overwrite each other. Same shape as {@code AiCompanySwitch}.
 */
public interface AiHubSettingsStore {

    /** The company's settings, or {@link AiHubSettings#defaults()} when it never saved any. */
    AiHubSettings load(UUID companyId);

    void save(UUID companyId, AiHubSettings settings, UUID actorId);
}
