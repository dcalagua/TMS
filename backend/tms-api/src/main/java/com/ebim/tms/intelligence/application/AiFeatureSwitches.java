package com.ebim.tms.intelligence.application;

import com.ebim.tms.intelligence.domain.AiFeatures;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code tms.ai.features.<code>.enabled}: the operator's kill switch for <b>one</b> AI feature (ADR-035
 * addendum "Evals and kill switches"). Every feature is on unless switched off here, so an installation
 * that never sets anything behaves exactly as before; switching one off leaves every other AI feature,
 * the installation switch and the company switches untouched.
 *
 * <p>Configuration only - no table, no migration, no endpoint: a misbehaving feature is turned off by
 * whoever operates the deployment (an environment variable and a restart), not by a tenant. «Centro de
 * IA» shows the switch read-only.
 *
 * <p>The code is the metering code of {@link AiFeatures} and is matched loosely, so each of these switch
 * the order reader off: {@code tms.ai.features.ORDER_INTAKE.enabled=false},
 * {@code tms.ai.features.order-intake.enabled=false} and the environment variable
 * {@code TMS_AI_FEATURES_ORDERINTAKE_ENABLED=false}.
 *
 * @param features per feature code; a code not listed is on
 */
@ConfigurationProperties(prefix = "tms.ai")
public record AiFeatureSwitches(Map<String, Toggle> features) {

    /** @param enabled false switches the feature off for every company of the installation */
    public record Toggle(@DefaultValue("true") boolean enabled) {
    }

    public AiFeatureSwitches {
        Map<String, Toggle> normalized = new LinkedHashMap<>();
        if (features != null) {
            features.forEach((key, toggle) -> {
                if (key != null && toggle != null) {
                    normalized.put(normalize(key), toggle);
                }
            });
        }
        features = Map.copyOf(normalized);
    }

    /** Nothing switched off: what an installation that sets nothing gets. */
    public static AiFeatureSwitches allOn() {
        return new AiFeatureSwitches(Map.of());
    }

    /** A copy with these features switched off - for tests and the eval harness. */
    public static AiFeatureSwitches withDisabled(String... featureCodes) {
        Map<String, Toggle> off = new LinkedHashMap<>();
        for (String code : featureCodes) {
            off.put(code, new Toggle(false));
        }
        return new AiFeatureSwitches(off);
    }

    public boolean isEnabled(String feature) {
        if (feature == null) {
            return true;
        }
        Toggle toggle = features.get(normalize(feature));
        return toggle == null || toggle.enabled();
    }

    /** The configured keys that name no known feature: a typo here would otherwise switch nothing off. */
    public List<String> unknownKeys(Collection<String> knownFeatures) {
        List<String> known = knownFeatures.stream().map(AiFeatureSwitches::normalize).toList();
        return features.keySet().stream().filter(key -> !known.contains(key)).sorted().toList();
    }

    /** Lower case, letters and digits only: {@code ORDER_INTAKE}, {@code order-intake} and {@code orderintake} are one key. */
    static String normalize(String key) {
        return key.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    @Override
    public String toString() {
        return "AiFeatureSwitches" + features;
    }
}
