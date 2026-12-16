package com.ebim.tms.intelligence.application.hub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ebim.tms.intelligence.application.AiFeatureSwitches;
import com.ebim.tms.intelligence.application.AiSettingsService;
import com.ebim.tms.intelligence.application.AiSettingsView;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskProperties;
import com.ebim.tms.intelligence.application.port.AiHubSettingsStore;
import com.ebim.tms.intelligence.application.port.AiUsageStatistics;
import com.ebim.tms.intelligence.application.port.DelayRiskModelStore;
import com.ebim.tms.intelligence.domain.AiAvailability;
import com.ebim.tms.intelligence.domain.AiFeatures;
import com.ebim.tms.planning.application.SequenceSavingsService;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** «Centro de IA» shows the operator's kill switches: which feature is off, why, and the property that switches it. */
class AiHubKillSwitchTest {

    private static final CompanyScope SCOPE = new CompanyScope(UUID.randomUUID(), "C1", "Company", "America/Lima",
            UUID.randomUUID(), "O1", "Org", Set.of(Permission.INTELLIGENCE_COPILOT_READ));

    private AiHubView hub(AiAvailability companyAvailability, AiFeatureSwitches switches) {
        AiSettingsService settings = mock(AiSettingsService.class);
        when(settings.view(SCOPE)).thenReturn(new AiSettingsView(companyAvailability,
                companyAvailability != AiAvailability.INSTALLATION_DISABLED, true, "claude-opus-5-5", 200_000, 0));
        AiUsageStatistics usage = mock(AiUsageStatistics.class);
        when(usage.byFeatureSince(any(), any())).thenReturn(List.of());
        when(usage.lastUse(any())).thenReturn(List.of());
        DelayRiskModelStore models = mock(DelayRiskModelStore.class);
        when(models.load(any())).thenReturn(Optional.empty());
        AiHubSettingsStore store = mock(AiHubSettingsStore.class);
        when(store.load(any())).thenReturn(AiHubSettings.defaults());
        AiHubService service = new AiHubService(settings, usage, models, DelayRiskProperties.defaults(),
                mock(SequenceSavingsService.class), store, new ProactiveAlertProperties(false, Duration.ofMinutes(10)),
                switches, Clock.fixed(Instant.parse("2026-11-30T15:00:00Z"), ZoneOffset.UTC));
        return service.hub(SCOPE);
    }

    private static AiHubView.Capability capability(AiHubView view, String code) {
        return view.capabilities().stream().filter(capability -> capability.code().equals(code)).findFirst()
                .orElseThrow();
    }

    @Test
    @DisplayName("a feature switched off reads FEATURE_DISABLED with its property; the others stay ENABLED")
    void oneOff() {
        AiHubView view = hub(AiAvailability.ENABLED, AiFeatureSwitches.withDisabled(AiFeatures.ORDER_INTAKE));

        AiHubView.Capability intake = capability(view, "ORDER_INTAKE");
        assertThat(intake.on()).isFalse();
        assertThat(intake.reason()).isEqualTo("FEATURE_DISABLED");
        assertThat(intake.detail()).containsEntry("featureSwitch", false)
                .containsEntry("featureSwitchProperty", "tms.ai.features.order-intake.enabled");
        assertThat(capability(view, "ASK_TMS").reason()).isEqualTo("ENABLED");
        assertThat(capability(view, "DELAY_RISK").on()).isTrue();

        assertThat(view.featureSwitches()).hasSize(AiFeatures.ALL.size());
        assertThat(view.featureSwitches()).filteredOn(featureSwitch -> !featureSwitch.enabled())
                .extracting(AiHubView.FeatureSwitch::feature).containsExactly(AiFeatures.ORDER_INTAKE);
    }

    @Test
    @DisplayName("the installation's answer comes first: AI off for the installation reads INSTALLATION_DISABLED")
    void installationFirst() {
        AiHubView view = hub(AiAvailability.INSTALLATION_DISABLED,
                AiFeatureSwitches.withDisabled(AiFeatures.ORDER_INTAKE));

        assertThat(capability(view, "ORDER_INTAKE").reason()).isEqualTo("INSTALLATION_DISABLED");
    }

    @Test
    @DisplayName("the kill switch is reported over the company's own switch")
    void overCompany() {
        AiHubView view = hub(AiAvailability.COMPANY_DISABLED, AiFeatureSwitches.withDisabled(AiFeatures.DOCUMENT_READER));

        assertThat(capability(view, "DOCUMENT_READER").reason()).isEqualTo("FEATURE_DISABLED");
        assertThat(capability(view, "ORDER_INTAKE").reason()).isEqualTo("COMPANY_DISABLED");
    }
}
