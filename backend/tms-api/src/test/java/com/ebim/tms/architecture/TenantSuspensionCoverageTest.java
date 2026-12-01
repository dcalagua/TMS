package com.ebim.tms.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.iam.provisioning.api.PlatformProvisioningPaths;
import com.ebim.tms.integration.security.IntegrationSecurityConfig;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.SecurityConfig;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

/**
 * The structural half of ADR-021: the tenant suspension filter is the single enforcement point, so it
 * must sit in front of EVERY business write.
 *
 * <p>TMS has no database trigger for this (every write goes React -> Spring -> PostgreSQL, ADR-001), so
 * the equivalent of "every business table carries the trigger" is "every write route is behind the
 * filter": the filter gates company-scoped requests of the user chain ({@code /api/v1}) and of the
 * partner chain ({@code /integration}). A write route under {@code /api/v1} that takes no
 * {@link CompanyScope} would not be gated, and one outside the three known prefixes would be served by
 * a chain nobody reviewed - both fail here.
 *
 * <p>Exempt, by contract: {@code /internal/platform-provisioning/**} (tenant creation, entitlements,
 * lifecycle) - the MasterAdmin channel that lifts a suspension must stay open.
 */
class TenantSuspensionCoverageTest {

    private static final String API = "/api/v1";
    private static final String BASE_PATH_PLACEHOLDER = "${tms.api.base-path}";
    private static final Set<RequestMethod> WRITES =
            Set.of(RequestMethod.POST, RequestMethod.PUT, RequestMethod.PATCH, RequestMethod.DELETE);

    /**
     * Write routes under /api/v1 allowed without a company scope, each with a reason.
     *
     * <p>{@code /auth/password-reset} (ADR-031): anonymous, so it has no company to be scoped to, and
     * it must keep working while a tenant is suspended - asking for a new password is part of signing
     * in, which the lifecycle contract keeps allowed. It writes no tenant data.
     *
     * <p>{@code /public/tracking/{token}/survey} (V80, ADR-029 addendum): anonymous - the token is the
     * credential and the tenant comes from its hash, not from a header - so the filter cannot see it.
     * {@code PublicTrackingService.survey} applies the lifecycle itself: a suspended tenant gets the
     * same 404 as a dead link.
     *
     * <p>{@code /public/tracking/widget/{widgetKey}/lookup} (V86, ADR-029 addendum 2): anonymous - the widget
     * key is a public identifier and the tenant comes from it, not from a header - so the filter cannot see
     * it. It writes (a short-lived tracking link, a lockout count), so {@code TrackingWidgetLookupService}
     * applies the lifecycle itself, like the survey: a suspended tenant gets the same 404 as a wrong number.
     */
    private static final Set<String> UNSCOPED_API_WRITES = Set.of(API + "/auth/password-reset",
            API + "/public/tracking/{token}/survey",
            API + "/public/tracking/widget/{widgetKey}/lookup");

    /**
     * Anonymous authentication writes the API does have, on purpose. Unscoped (above), so the
     * suspension filter never sees them and a suspended tenant's people can still recover access.
     */
    private static final Set<String> ANONYMOUS_AUTH_WRITES = Set.of(API + "/auth/password-reset");

    /**
     * Write routes under /integration that are NOT on the partner chain, each with a reason.
     *
     * <p>The order connector webhooks (ADR-038): Shopify and WooCommerce sign the body instead of sending a
     * bearer credential, so they sit on {@code OrderConnectorWebhookSecurityConfig}'s chain, which binds no
     * company and runs no {@code TenantSuspensionFilter}. The company is the connector's, learnt from the id
     * in the URL, and {@code CommerceWebhookService} applies the lifecycle itself through
     * {@code OrderConnectorRuntime.requireOperational} - the same 423 {@code TENANT_SUSPENDED} - after the
     * signature verifies and before anything is written. {@link #connectorWebhooksEnforceTheLifecycle()}
     * keeps that call in place.
     */
    private static final Set<String> CONNECTOR_WEBHOOK_WRITES = Set.of(
            "/integration/v1/connectors/{connectorId}/shopify",
            "/integration/v1/connectors/{connectorId}/woocommerce",
            "/integration/v1/connectors/{connectorId}/jumpseller",
            "/integration/v1/connectors/{connectorId}/tiendanube");

    record Route(String controller, String method, String path, boolean companyScoped) {}

    @Test
    @DisplayName("every write route is a company-scoped /api/v1 route, an /integration route, or the platform channel")
    void everyWriteIsBehindTheFilter() throws ClassNotFoundException {
        List<Route> routes = writeRoutes();
        assertThat(routes).as("the scan must find the application's write routes").hasSizeGreaterThan(50);

        List<String> uncovered = new ArrayList<>();
        for (Route route : routes) {
            if (route.path().startsWith(PlatformProvisioningPaths.BASE)) {
                continue;
            }
            if (CONNECTOR_WEBHOOK_WRITES.contains(route.path())) {
                // Signed shop webhooks: the service enforces the lifecycle (see the set's javadoc).
                continue;
            }
            if (route.path().startsWith("/integration/")) {
                // The partner chain binds the credential's company before the filter: always scoped.
                continue;
            }
            if (route.path().startsWith(API + "/")) {
                if (!route.companyScoped() && !UNSCOPED_API_WRITES.contains(route.path())) {
                    uncovered.add(route + " takes no CompanyScope, so the suspension filter would not see it");
                }
                continue;
            }
            uncovered.add(route + " is outside /api/v1, /integration and the platform channel");
        }
        assertThat(uncovered).isEmpty();
    }

    /**
     * V93 (ADR-041, ADR-029 addendum 3): {@code GET /public/tracking/{token}/proof-of-delivery} is a new
     * anonymous route, and a read - ADR-021 keeps reads open while a tenant is suspended, exactly as the
     * tracking page itself. It must stay a read: a write there would be unscoped and outside the filter,
     * so this fails the day someone adds one instead of listing it in {@link #UNSCOPED_API_WRITES}.
     */
    @Test
    @DisplayName("the public delivery receipt is a read: no write route exists on it")
    void publicReceiptIsARead() throws ClassNotFoundException {
        assertThat(writeRoutes())
                .filteredOn(route -> route.path().contains("/public/") && route.path().contains("proof-of-delivery"))
                .isEmpty();
    }

    @Test
    @DisplayName("the order connector webhooks exist as listed and enforce the lifecycle in the service")
    void connectorWebhooksEnforceTheLifecycle() throws ClassNotFoundException, IOException {
        assertThat(writeRoutes())
                .filteredOn(route -> CONNECTOR_WEBHOOK_WRITES.contains(route.path()))
                .as("every exemption must name a real route, or it is dead")
                .hasSize(CONNECTOR_WEBHOOK_WRITES.size());
        Path main = Path.of("src", "main", "java");
        assertThat(source(main, com.ebim.tms.integration.connector.application.CommerceWebhookService.class))
                .contains("runtime.requireOperational(");
        assertThat(source(main, com.ebim.tms.integration.connector.application.OdooPollService.class))
                .contains("runtime.requireOperational(");
        assertThat(source(main, com.ebim.tms.integration.connector.application.SapB1PollService.class))
                .contains("runtime.requireOperational(");
        assertThat(source(main, com.ebim.tms.integration.connector.application.OrderConnectorService.class))
                .contains("runtime.requireOperational(");
    }

    @Test
    @DisplayName("both tenant chains register the filter, and the MasterAdmin chain does not")
    void bothTenantChainsRegisterTheFilter() throws IOException {
        Path main = Path.of("src", "main", "java");
        assertThat(source(main, SecurityConfig.class)).contains("new TenantSuspensionFilter(");
        assertThat(source(main, IntegrationSecurityConfig.class)).contains("new TenantSuspensionFilter(");
        assertThat(source(main, com.ebim.tms.iam.provisioning.security.PlatformProvisioningSecurityConfig.class))
                .doesNotContain("new TenantSuspensionFilter(");
    }

    /**
     * Contract section 5: login stays allowed. TMS keeps it allowed by having no authentication or
     * session route at all - login, refresh, logout and password changes go from the browser to
     * Supabase Auth, company selection is a header - so a route of that kind appearing in the API
     * must be added to {@code TenantSuspensionFilter.SESSION_STATE_WRITES} consciously.
     */
    @Test
    @DisplayName("no authentication or session write lives in the API, and every session-state exemption matches a real route")
    void loginAndSessionAreOutsideTheFilter() throws ClassNotFoundException {
        List<Route> routes = writeRoutes();
        assertThat(routes)
                .filteredOn(route -> route.path().toLowerCase().matches(
                        ".*/(login|logout|signin|signout|session|sessions|token|refresh|password|auth|preferences)(/.*)?"))
                .filteredOn(route -> !ANONYMOUS_AUTH_WRITES.contains(route.path()))
                .as("an auth/session write in the API would be blocked by a suspension; exempt it explicitly")
                .isEmpty();
        // The ones that exist must stay unscoped, or a suspension would start refusing them.
        assertThat(routes)
                .filteredOn(route -> ANONYMOUS_AUTH_WRITES.contains(route.path()))
                .hasSize(ANONYMOUS_AUTH_WRITES.size())
                .allSatisfy(route -> assertThat(route.companyScoped()).isFalse());

        org.springframework.util.AntPathMatcher matcher = new org.springframework.util.AntPathMatcher();
        for (String pattern : com.ebim.tms.shared.security.TenantSuspensionFilter.SESSION_STATE_WRITES) {
            assertThat(routes)
                    .as("exemption %s must match an existing write route, or it is dead", pattern)
                    .anyMatch(route -> matcher.match(pattern, route.path().replaceAll("\\{[^}]+}", "x")));
        }
    }

    private static String source(Path root, Class<?> type) throws IOException {
        return Files.readString(root.resolve(type.getName().replace('.', '/') + ".java"));
    }

    private static List<Route> writeRoutes() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<Route> routes = new ArrayList<>();
        for (BeanDefinition candidate : scanner.findCandidateComponents("com.ebim.tms")) {
            Class<?> controller = Class.forName(candidate.getBeanClassName());
            if (controller.getEnclosingClass() != null) {
                continue; // test-only controllers nested in test classes
            }
            String base = firstPath(AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class));
            for (Method method : controller.getDeclaredMethods()) {
                RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (mapping == null || Arrays.stream(mapping.method()).noneMatch(WRITES::contains)) {
                    continue;
                }
                String path = (base + firstPath(mapping)).replace(BASE_PATH_PLACEHOLDER, API);
                boolean scoped = Arrays.stream(method.getParameterTypes()).anyMatch(CompanyScope.class::equals);
                routes.add(new Route(controller.getSimpleName(), method.getName(), path, scoped));
            }
        }
        return routes;
    }

    private static String firstPath(RequestMapping mapping) {
        if (mapping == null || mapping.path().length == 0) {
            return "";
        }
        return mapping.path()[0];
    }
}
