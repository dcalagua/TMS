package com.ebim.tms.integration.connector.security;

import com.ebim.tms.shared.api.ApiExceptionResponder;
import com.ebim.tms.shared.security.BoundedBodyFilter;
import com.ebim.tms.shared.security.TmsAccessDeniedHandler;
import com.ebim.tms.shared.security.TmsAuthenticationEntryPoint;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/**
 * The chain for the shop webhooks of the order connectors (ADR-038), ahead of the partner chain.
 *
 * <pre>
 *   HIGHEST_PRECEDENCE       THIS                                 /integration/v1/connectors/{id}/{shopify|woocommerce|jumpseller|tiendanube}
 *   HIGHEST_PRECEDENCE + 1   IntegrationSecurityConfig            /integration/**
 *   HIGHEST_PRECEDENCE + 2   PlatformProvisioningSecurityConfig   /internal/platform-provisioning/**
 *   HIGHEST_PRECEDENCE + 3   PublicTrackingSecurityConfig         ${base}/public/**
 *   (last, no matcher)       SecurityConfig                       everything else
 * </pre>
 *
 * <h2>Why these routes cannot be on the partner chain</h2>
 *
 * <p>Shopify, WooCommerce, Jumpseller and Tiendanube (V92) cannot send {@code Authorization: Bearer tmsc_...}; what they send is an
 * HMAC of the body under a secret both sides hold. So this chain reads no token at all and admits exactly
 * {@code POST} on these routes; the credential check is the signature, done by
 * {@code CommerceWebhookService} on the raw bytes before anything is read or written. Everything else that
 * falls under the matcher (another method) is denied.
 *
 * <h2>What the partner chain's filters become here</h2>
 *
 * <p>The company is not on the request: it is the connector's, resolved from the id in the URL. The
 * suspension (ADR-021) and commercial (ADR-017) gates are therefore applied by the service once it knows
 * the company - {@code TenantSuspensionCoverageTest} lists both routes with that reason - and every write
 * after them runs as the connector's integration credential, bound to its company, under RLS.
 *
 * <p>No CORS (a shop's server is not a browser) and no CSRF (no cookie, no session).
 */
@Configuration
public class OrderConnectorWebhookSecurityConfig {

    public static final String SHOPIFY_WEBHOOK = "/integration/v1/connectors/*/shopify";
    public static final String WOOCOMMERCE_WEBHOOK = "/integration/v1/connectors/*/woocommerce";
    public static final String JUMPSELLER_WEBHOOK = "/integration/v1/connectors/*/jumpseller";
    public static final String TIENDANUBE_WEBHOOK = "/integration/v1/connectors/*/tiendanube";

    /**
     * The largest webhook body read (security review 2026-11-30, NS-01). The chain is anonymous and the
     * signature can only be checked over the whole body, so without a bound anyone who knows - or guesses -
     * the URL shape could make the server buffer an arbitrary body before being refused. A Shopify or
     * WooCommerce order is a few kilobytes; 2 MB is the dispatch document's limit and ample for one order.
     */
    public static final int MAX_BODY_BYTES = 2 * 1024 * 1024;

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public SecurityFilterChain orderConnectorWebhookSecurityFilterChain(HttpSecurity http,
            TmsAuthenticationEntryPoint authenticationEntryPoint, TmsAccessDeniedHandler accessDeniedHandler,
            ApiExceptionResponder apiExceptionResponder) throws Exception {
        http
                .securityMatcher(SHOPIFY_WEBHOOK, WOOCOMMERCE_WEBHOOK, JUMPSELLER_WEBHOOK, TIENDANUBE_WEBHOOK)
                .csrf(csrf -> csrf.disable())
                .addFilterAfter(new BoundedBodyFilter(apiExceptionResponder, MAX_BODY_BYTES),
                        SecurityContextHolderFilter.class)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .logout(logout -> logout.disable())
                .requestCache(cache -> cache.disable())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, SHOPIFY_WEBHOOK, WOOCOMMERCE_WEBHOOK, JUMPSELLER_WEBHOOK,
                                TIENDANUBE_WEBHOOK).permitAll()
                        .anyRequest().denyAll())
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .headers(headers -> headers
                        .frameOptions(frame -> frame.deny())
                        .contentTypeOptions(Customizer.withDefaults())
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER))
                        .httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true)));
        return http.build();
    }
}
