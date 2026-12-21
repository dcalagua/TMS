package com.ebim.tms.intelligence.application;

import com.ebim.tms.intelligence.domain.AiAvailability;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import org.jspecify.annotations.Nullable;

/**
 * Where AI assistance stands for the selected company.
 *
 * @param availability the first gate that says no, or {@code ENABLED}
 * @param installationEnabled {@code tms.ai.enabled}
 * @param companyEnabled this company's switch ({@code company_settings.ai_enabled})
 * @param model the model calls are made with ({@code null} while the installation has AI off)
 * @param dailyTokenBudget per company and UTC day; 0 = no ceiling
 * @param tokensUsedToday spent since 00:00 UTC, as the provider reported it
 */
@DeclaredNullability
public record AiSettingsView(
        AiAvailability availability,
        boolean installationEnabled,
        boolean companyEnabled,
        @Nullable String model,
        long dailyTokenBudget,
        long tokensUsedToday) {
}
