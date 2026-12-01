package com.ebim.tms.intelligence.application.hub;

/**
 * {@code PUT /intelligence/hub/settings}. A null member keeps what is stored; {@code assumptions}
 * replaces the stored object whole (a null field inside it is its default).
 */
public record AiHubSettingsRequest(Boolean proactiveAlerts, AiValueAssumptions assumptions) {
}
