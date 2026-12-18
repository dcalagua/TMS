package com.ebim.tms.intelligence.application;

import com.ebim.tms.intelligence.domain.AiEffort;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code tms.ai.*} (ADR-035). Every default is the safe one: off, a bounded budget, a short cache.
 *
 * <p>{@code toString} never prints the API key - Spring's binder and an innocent debug line both
 * print configuration records.
 *
 * @param enabled installation switch; the Anthropic adapter exists only when true
 * @param model model id ({@code claude-opus-5-5} by default)
 * @param effort default thinking effort for features that do not ask for one
 * @param maxOutputTokens default output ceiling per call
 * @param dailyTokenBudget per company and UTC day, input + output; {@code 0} = no ceiling
 * @param cacheTtl how long a narrated situation is served from memory
 * @param requestTimeout per provider call
 * @param serverSideFallback send {@code fallbacks: "default"} with the
 *     {@code server-side-fallback-2026-07-01} beta, so a classifier decline is retried server-side
 * @param anthropic provider credentials
 */
@ConfigurationProperties(prefix = "tms.ai")
public record AiProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("claude-opus-5-5") String model,
        @DefaultValue("low") String effort,
        @DefaultValue("4000") int maxOutputTokens,
        @DefaultValue("200000") long dailyTokenBudget,
        @DefaultValue("10m") Duration cacheTtl,
        @DefaultValue("60s") Duration requestTimeout,
        @DefaultValue("true") boolean serverSideFallback,
        @DefaultValue Anthropic anthropic) {

    public AiProperties {
        model = model == null || model.isBlank() ? "claude-opus-5-5" : model.trim();
        maxOutputTokens = maxOutputTokens <= 0 ? 4000 : maxOutputTokens;
        dailyTokenBudget = Math.max(0, dailyTokenBudget);
        cacheTtl = cacheTtl == null || cacheTtl.isNegative() ? Duration.ofMinutes(10) : cacheTtl;
        requestTimeout = requestTimeout == null || requestTimeout.isNegative() || requestTimeout.isZero()
                ? Duration.ofSeconds(60) : requestTimeout;
        anthropic = anthropic == null ? new Anthropic(null) : anthropic;
    }

    /** The installation defaults: AI off. */
    public static AiProperties defaults() {
        return new AiProperties(false, null, "low", 4000, 200_000, null, null, true, null);
    }

    public AiEffort defaultEffort() {
        return AiEffort.parse(effort, AiEffort.LOW);
    }

    /** @param apiKey from {@code TMS_AI_ANTHROPIC_API_KEY}; never logged, never returned */
    public record Anthropic(String apiKey) {

        public boolean configured() {
            return apiKey != null && !apiKey.isBlank();
        }

        @Override
        public String toString() {
            return "Anthropic[apiKey=" + (configured() ? "<set>" : "<unset>") + "]";
        }
    }

    @Override
    public String toString() {
        return "AiProperties[enabled=" + enabled + ", model=" + model + ", effort=" + effort
                + ", maxOutputTokens=" + maxOutputTokens + ", dailyTokenBudget=" + dailyTokenBudget
                + ", cacheTtl=" + cacheTtl + ", requestTimeout=" + requestTimeout
                + ", serverSideFallback=" + serverSideFallback + ", anthropic=" + anthropic + "]";
    }
}
