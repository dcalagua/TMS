package com.ebim.tms.shared.api;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.actuate.info.Info;
import org.springframework.boot.actuate.info.InfoContributor;
import org.springframework.boot.info.BuildProperties;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Adds {@code release} to {@code /actuator/info}: the deployed commit, the Maven version and the active
 * profiles, resolved exactly as {@code GET /api/v1/system/info} resolves them
 * ({@link SystemInfoController#resolveCommit}), so the two can never disagree.
 *
 * <p>{@code /actuator/info} needs a signed-in user ({@code SecurityConfig}); the anonymous answer to
 * "which build is live" stays {@code /api/v1/system/info}. {@code build} (from
 * {@code build-info.properties}) is published by Spring Boot's own contributor beside this one.
 *
 * <p>{@code environment} is {@code TMS_ENVIRONMENT} ({@code local}, {@code qas}, {@code prd}), the same
 * value that tags every metric; absent stays absent.
 */
@Component
public class ReleaseInfoContributor implements InfoContributor {

    private final Environment environment;
    private final ObjectProvider<BuildProperties> buildProperties;

    public ReleaseInfoContributor(Environment environment, ObjectProvider<BuildProperties> buildProperties) {
        this.environment = environment;
        this.buildProperties = buildProperties;
    }

    @Override
    public void contribute(Info.Builder builder) {
        BuildProperties build = buildProperties.getIfAvailable();
        Map<String, Object> release = new LinkedHashMap<>();
        release.put("commit", SystemInfoController.resolveCommit(environment, build));
        release.put("version", build != null ? build.getVersion() : null);
        release.put("environment", environment.getProperty("tms.observability.environment"));
        release.put("profiles", List.of(environment.getActiveProfiles()));
        builder.withDetail("release", release);
    }
}
