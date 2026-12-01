package com.ebim.tms.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

/**
 * Security review 2026-11-30, NS-02: the deployed profile must not let a caller choose its own client
 * address. {@code FRAMEWORK} reads the leftmost {@code X-Forwarded-For} value - the caller's own - and every
 * per-address limit of the anonymous routes is keyed on {@code getRemoteAddr()}.
 */
class ForwardedHeadersStrategyTest {

    @Test
    @DisplayName("the prod profile resolves the client address with Tomcat's RemoteIpValve, never FRAMEWORK")
    void prodUsesNativeForwardedHeaders() throws IOException {
        List<PropertySource<?>> loaded = new YamlPropertySourceLoader()
                .load("application-prod", new ClassPathResource("application-prod.yml"));
        Object strategy = loaded.stream()
                .map(source -> source.getProperty("server.forward-headers-strategy"))
                .filter(value -> value != null)
                .findFirst()
                .orElse(null);
        assertThat(String.valueOf(strategy)).isEqualToIgnoringCase("native");
    }
}
