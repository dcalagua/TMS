package com.ebim.tms.shared.security;

import com.ebim.tms.shared.api.ApiExceptionResponder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The security chain of {@code GET /actuator/prometheus}: a machine credential of its own, and nothing
 * else ({@code docs/operations/OBSERVABILITY.md} section 1).
 *
 * <p><b>Why not the user chain.</b> A metrics scraper is not a person with a Supabase session and a
 * company, and it must not become one: handing it a user's JWT would give it every permission that user
 * holds. It gets a static bearer token instead, {@code TMS_METRICS_SCRAPE_TOKEN}, that opens this one
 * route and no other.
 *
 * <p><b>Closed unless configured.</b> With no token set, or one shorter than
 * {@link #MINIMUM_TOKEN_LENGTH} characters, every request is refused - there is no default, and no
 * profile relaxes it. Every refusal is the same {@code 404}, as on the public tracking chain: a scanner
 * learns nothing about whether metrics exist here.
 *
 * <p>The comparison is over SHA-256 digests with {@link MessageDigest#isEqual}, so neither the token's
 * content nor its length leaks through timing.
 */
@Configuration
public class MetricsScrapeSecurityConfig {

    public static final String PROMETHEUS_PATH = "/actuator/prometheus";

    /** 32 characters: the same floor as {@code TMS_WEBHOOK_SECRET_KEY}. */
    static final int MINIMUM_TOKEN_LENGTH = 32;

    static final String SCRAPE_AUTHORITY = "METRICS_SCRAPE";

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE + 4)
    public SecurityFilterChain metricsScrapeSecurityFilterChain(
            HttpSecurity http,
            ApiExceptionResponder apiExceptionResponder,
            @Value("${tms.observability.scrape-token:}") String scrapeToken) throws Exception {

        PublicTrackingSecurityConfig.NotFoundAnswer notFound =
                new PublicTrackingSecurityConfig.NotFoundAnswer(apiExceptionResponder);

        http
                .securityMatcher(PROMETHEUS_PATH)
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .logout(logout -> logout.disable())
                .requestCache(cache -> cache.disable())
                .anonymous(anonymous -> anonymous.disable())
                .addFilterAfter(new ScrapeTokenFilter(scrapeToken), SecurityContextHolderFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, PROMETHEUS_PATH).hasAuthority(SCRAPE_AUTHORITY)
                        .anyRequest().denyAll())
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(notFound)
                        .accessDeniedHandler(notFound))
                .headers(headers -> headers
                        .frameOptions(frame -> frame.deny())
                        .contentTypeOptions(Customizer.withDefaults())
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER))
                        .httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true)));

        return http.build();
    }

    /** Authenticates the request when, and only when, it carries the configured token. */
    static final class ScrapeTokenFilter extends OncePerRequestFilter {

        private static final String BEARER = "Bearer ";

        private final byte[] expectedDigest;
        private final SecurityContextHolderStrategy contexts = SecurityContextHolder.getContextHolderStrategy();

        ScrapeTokenFilter(String configuredToken) {
            String token = configuredToken == null ? "" : configuredToken.trim();
            this.expectedDigest = token.length() >= MINIMUM_TOKEN_LENGTH ? digest(token) : null;
        }

        boolean enabled() {
            return expectedDigest != null;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            if (expectedDigest != null && matches(request.getHeader(HttpHeaders.AUTHORIZATION))) {
                SecurityContext context = contexts.createEmptyContext();
                context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                        "metrics-scraper", null, List.of(new SimpleGrantedAuthority(SCRAPE_AUTHORITY))));
                contexts.setContext(context);
            }
            chain.doFilter(request, response);
        }

        private boolean matches(String header) {
            if (header == null || !header.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
                return false;
            }
            String presented = header.substring(BEARER.length()).trim();
            return !presented.isEmpty() && MessageDigest.isEqual(expectedDigest, digest(presented));
        }

        private static byte[] digest(String value) {
            try {
                return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            } catch (NoSuchAlgorithmException impossible) {
                throw new IllegalStateException("SHA-256 is required of every JVM", impossible);
            }
        }
    }
}
