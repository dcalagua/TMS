package com.ebim.tms.shared.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.util.UrlPathHelper;

/**
 * CORS for the anonymous area (V86, ADR-029 addendum 2): the tracking widget lookup accepts, besides the TMS
 * frontend, exactly the origins its widget key lists - and only {@code POST}, only {@code Content-Type} and
 * {@code Accept}, never credentials. Every other path of the area gets the application's own configuration.
 *
 * <p>The list is per key and changes when the office edits it, so it cannot be a static
 * {@code UrlBasedCorsConfigurationSource} entry; {@link WidgetCorsOrigins} answers from a half-minute memory.
 */
public class WidgetAwareCorsConfigurationSource implements CorsConfigurationSource {

    private static final AntPathMatcher MATCHER = new AntPathMatcher();

    private final CorsConfigurationSource delegate;
    private final String widgetLookupPattern;
    private final List<String> frontendOrigins;
    private final WidgetCorsOrigins widgetOrigins;

    public WidgetAwareCorsConfigurationSource(CorsConfigurationSource delegate, String widgetLookupPattern,
            List<String> frontendOrigins, WidgetCorsOrigins widgetOrigins) {
        this.delegate = delegate;
        this.widgetLookupPattern = widgetLookupPattern.replace("/*/", "/{widgetKey}/");
        this.frontendOrigins = List.copyOf(frontendOrigins);
        this.widgetOrigins = widgetOrigins;
    }

    @Override
    public CorsConfiguration getCorsConfiguration(HttpServletRequest request) {
        String path = UrlPathHelper.defaultInstance.getPathWithinApplication(request);
        if (!MATCHER.match(widgetLookupPattern, path)) {
            return delegate.getCorsConfiguration(request);
        }
        Map<String, String> variables = MATCHER.extractUriTemplateVariables(widgetLookupPattern, path);
        LinkedHashSet<String> origins = new LinkedHashSet<>(frontendOrigins);
        origins.addAll(widgetOrigins.allowedOrigins(variables.get("widgetKey")));

        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(new ArrayList<>(origins));
        configuration.setAllowedMethods(List.of("POST", "OPTIONS"));
        configuration.setAllowedHeaders(List.of(HttpHeaders.CONTENT_TYPE, HttpHeaders.ACCEPT));
        configuration.setAllowCredentials(false);
        configuration.setMaxAge(600L);
        return configuration;
    }
}
