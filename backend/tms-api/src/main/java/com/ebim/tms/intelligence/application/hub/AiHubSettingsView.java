package com.ebim.tms.intelligence.application.hub;

import com.ebim.tms.shared.openapi.DeclaredNullability;

/** {@link AiHubSettings} as {@code GET|PUT /intelligence/hub/settings} answer it. */
@DeclaredNullability
public record AiHubSettingsView(boolean proactiveAlerts, AiValueAssumptionsView assumptions) {

    public static AiHubSettingsView from(AiHubSettings settings) {
        return new AiHubSettingsView(settings.proactiveAlerts(), AiValueAssumptionsView.from(settings.assumptions()));
    }
}
