package com.ebim.tms.tracking.api.security;

import com.ebim.tms.shared.api.ApiExceptionResponder;
import com.ebim.tms.shared.security.CommercialAccessFilter;
import com.ebim.tms.shared.security.CommercialAccessGate;
import com.ebim.tms.shared.security.TenantOperationGate;
import com.ebim.tms.shared.security.TenantSuspensionFilter;
import com.ebim.tms.shared.security.TmsAccessDeniedHandler;
import com.ebim.tms.shared.security.TmsAuthenticationEntryPoint;
import com.ebim.tms.tracking.application.GpsProperties;
import com.ebim.tms.tracking.application.GpsWebhookService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/**
 * The security chain of the generic GPS webhook, {@code /integration/v1/gps/**} only (V85).
 *
 * <p>The same hardening as {@code IntegrationSecurityConfig} - stateless, no CORS (a vendor is a server,
 * not a browser), no CSRF, no form login, strict headers, and the commercial-access and tenant-suspension
 * filters (ADR-017, ADR-021) right after authentication - with a different authenticator: the
 * connection's HMAC signature instead of an integration bearer credential. A GPS vendor is configured
 * with a URL and a secret, the thing every telematics platform's "HTTP forwarding" screen can hold, and
 * is not issued an integration client with scopes it would never use.
 *
 * <p>Ordered before the integration chain ({@code HIGHEST_PRECEDENCE + 1}), whose matcher
 * {@code /integration/**} would otherwise claim these paths and ask for a bearer token.
 */
@Configuration
public class GpsWebhookSecurityConfig {

    public static final String GPS_WEBHOOK_PATH = "/integration/v1/gps/**";

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public SecurityFilterChain gpsWebhookSecurityFilterChain(
            HttpSecurity http,
            GpsWebhookService webhookService,
            GpsProperties properties,
            ApiExceptionResponder apiExceptionResponder,
            TmsAuthenticationEntryPoint authenticationEntryPoint,
            TmsAccessDeniedHandler accessDeniedHandler,
            ObjectProvider<CommercialAccessGate> commercialAccessGate,
            ObjectProvider<TenantOperationGate> tenantOperationGate) throws Exception {

        http
                .securityMatcher(GPS_WEBHOOK_PATH)
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .logout(logout -> logout.disable())
                .anonymous(anonymous -> anonymous.disable())
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .addFilterAfter(new GpsWebhookAuthenticationFilter(webhookService, apiExceptionResponder,
                        properties.webhook().maxBodyBytes()), SecurityContextHolderFilter.class)
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .headers(headers -> headers
                        .frameOptions(frame -> frame.deny())
                        .contentTypeOptions(Customizer.withDefaults())
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER))
                        .httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true)));

        commercialAccessGate.ifAvailable(gate -> http.addFilterAfter(
                new CommercialAccessFilter(gate, apiExceptionResponder), GpsWebhookAuthenticationFilter.class));
        tenantOperationGate.ifAvailable(gate -> http.addFilterAfter(
                new TenantSuspensionFilter(gate, apiExceptionResponder), GpsWebhookAuthenticationFilter.class));

        return http.build();
    }
}
