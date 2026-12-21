package com.ebim.tms.orders.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.orders.application.PublicTrackingService;
import com.ebim.tms.orders.application.PublicTrackingView;
import com.ebim.tms.orders.application.PublicWidgetLookupRequest;
import com.ebim.tms.orders.application.PublicWidgetLookupView;
import com.ebim.tms.orders.application.TrackingLinkProperties;
import com.ebim.tms.orders.application.TrackingWidgetLookupService;
import com.ebim.tms.orders.application.TrackingWidgetProperties;
import com.ebim.tms.orders.domain.CustomerTrackingStatus;
import com.ebim.tms.orders.domain.TrackingTimeline.StepCode;
import com.ebim.tms.orders.domain.TrackingTimeline.StepState;
import com.ebim.tms.shared.api.ApiExceptionHandler;
import com.ebim.tms.shared.api.ApiExceptionResponder;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.config.ApplicationConfig;
import com.ebim.tms.shared.security.PublicApiPaths;
import com.ebim.tms.shared.security.PublicTrackingSecurityConfig;
import com.ebim.tms.shared.security.SecurityConfig;
import com.ebim.tms.shared.security.SecurityTestConfiguration;
import com.ebim.tms.shared.security.TmsAccessDeniedHandler;
import com.ebim.tms.shared.security.TmsAuthenticationEntryPoint;
import com.ebim.tms.shared.security.TmsJwtAuthenticationConverter;
import com.ebim.tms.shared.security.TmsSecurityProperties;
import com.ebim.tms.shared.security.WidgetCorsOrigins;
import com.ebim.tms.shared.web.WebConfig;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The tracking widget lookup (V86, ADR-029 addendum 2) through the real filter chains with the service
 * mocked: what is served, the constant 404, the per-address, per-miss and per-key brakes, the minimum
 * response time and CORS limited to the key's origins. Needs no Docker; the database half (lockout, tenant
 * isolation, suspension) is {@code TrackingWidgetIntegrationTest}.
 */
@WebMvcTest(controllers = PublicTrackingController.class)
@Import({
    ApplicationConfig.class,
    SecurityConfig.class,
    PublicTrackingSecurityConfig.class,
    PublicApiPaths.class,
    TmsJwtAuthenticationConverter.class,
    TmsAuthenticationEntryPoint.class,
    TmsAccessDeniedHandler.class,
    ApiExceptionResponder.class,
    ApiExceptionHandler.class,
    WebConfig.class,
    PublicTrackingRateLimiter.class,
    TrackingWidgetRateLimiter.class,
    SecurityTestConfiguration.class
})
@EnableConfigurationProperties({TmsSecurityProperties.class, TrackingLinkProperties.class,
    TrackingWidgetProperties.class})
@TestPropertySource(properties = {
    "tms.tracking-widget.rate-limit.lookups-per-minute=4",
    "tms.tracking-widget.rate-limit.misses-per-ten-minutes=3",
    "tms.tracking-widget.rate-limit.lookups-per-key-per-minute=6",
    "tms.tracking-widget.minimum-response-time=60ms"
})
@ActiveProfiles("test")
class TrackingWidgetSecurityTest {

    private static final String LOOKUP = "/api/v1/public/tracking/widget/%s/lookup";
    private static final String SHOP = "https://shop.example.pe";
    private static final String BODY = "{\"orderNumber\":\"TO-000123\",\"verification\":\"4321\"}";
    private static final AtomicInteger ADDRESS = new AtomicInteger(1);
    private static final AtomicInteger KEYS = new AtomicInteger(1);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PublicTrackingService trackingService;

    @MockitoBean
    private TrackingWidgetLookupService lookups;

    @MockitoBean
    private WidgetCorsOrigins corsOrigins;

    @BeforeEach
    void origins() {
        when(corsOrigins.allowedOrigins(anyString())).thenReturn(List.of(SHOP));
    }

    @Test
    @DisplayName("a lookup is served anonymously, no-store, with the link and the published view only")
    void served() throws Exception {
        String key = nextKey();
        when(lookups.lookup(eq(key), any(PublicWidgetLookupRequest.class), isNull())).thenReturn(found());

        mockMvc.perform(from(post(LOOKUP.formatted(key))).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string("X-Robots-Tag", "noindex, nofollow"))
                .andExpect(jsonPath("$.trackingPath").value("/t/" + "a".repeat(43)))
                .andExpect(jsonPath("$.tracking.orderNumber").value("TO-000123"));
    }

    @Test
    @DisplayName("an Authorization header is not read, and every refusal is the same 404 - the body tells nothing")
    void refusalsAreOne404() throws Exception {
        String key = nextKey();
        when(lookups.lookup(anyString(), any(), any())).thenThrow(new ResourceNotFoundException(
                "No order matches that number and verification."));

        String first = mockMvc.perform(from(post(LOOKUP.formatted(key))).header("Authorization", "Bearer garbage")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
        String second = mockMvc.perform(from(post(LOOKUP.formatted("not-a-key")))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
        assertThat(second.replaceAll("\"(instance|path|correlationId|timestamp|traceId)\":\"[^\"]*\"", ""))
                .isEqualTo(first.replaceAll("\"(instance|path|correlationId|timestamp|traceId)\":\"[^\"]*\"", ""));
        // Only POST, only this depth.
        mockMvc.perform(from(get(LOOKUP.formatted(key)))).andExpect(status().isNotFound());
        mockMvc.perform(from(put(LOOKUP.formatted(key)))).andExpect(status().isNotFound());
        mockMvc.perform(from(delete(LOOKUP.formatted(key)))).andExpect(status().isNotFound());
        mockMvc.perform(from(post(LOOKUP.formatted(key) + "/more"))).andExpect(status().isNotFound());
        mockMvc.perform(from(post("/api/v1/public/tracking/widget/" + key))).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("every answer - found or not - takes at least the minimum response time")
    void minimumResponseTime() throws Exception {
        String key = nextKey();
        when(lookups.lookup(anyString(), any(), any())).thenThrow(new ResourceNotFoundException("x"));
        long started = System.nanoTime();
        mockMvc.perform(from(post(LOOKUP.formatted(key))).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isNotFound());
        assertThat((System.nanoTime() - started) / 1_000_000).isGreaterThanOrEqualTo(60);

        String other = nextKey();
        when(lookups.lookup(eq(other), any(), any())).thenReturn(found());
        started = System.nanoTime();
        mockMvc.perform(from(post(LOOKUP.formatted(other))).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());
        assertThat((System.nanoTime() - started) / 1_000_000).isGreaterThanOrEqualTo(60);
    }

    @Test
    @DisplayName("three misses and the address is refused even for a right answer, before the service is asked")
    void missesBlockTheAddress() throws Exception {
        String key = nextKey();
        String address = nextAddress();
        when(lookups.lookup(eq(key), any(), any())).thenThrow(new ResourceNotFoundException("x"));
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(at(post(LOOKUP.formatted(key)), address).contentType(MediaType.APPLICATION_JSON)
                    .content(BODY)).andExpect(status().isNotFound());
        }
        String good = nextKey();
        mockMvc.perform(at(post(LOOKUP.formatted(good)), address).contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
        verify(lookups, never()).lookup(eq(good), any(), any());
    }

    @Test
    @DisplayName("an address over its per-minute quota gets 429 with Retry-After")
    void perAddressQuota() throws Exception {
        String address = nextAddress();
        String key = nextKey();
        when(lookups.lookup(eq(key), any(), any())).thenReturn(found());
        for (int i = 0; i < 4; i++) {
            mockMvc.perform(at(post(LOOKUP.formatted(key)), address).contentType(MediaType.APPLICATION_JSON)
                    .content(BODY)).andExpect(status().isOk());
        }
        mockMvc.perform(at(post(LOOKUP.formatted(key)), address).contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
    }

    @Test
    @DisplayName("one widget key has a ceiling of its own, whichever addresses use it")
    void perKeyCeiling() throws Exception {
        String key = nextKey();
        when(lookups.lookup(eq(key), any(), any())).thenReturn(found());
        for (int i = 0; i < 6; i++) {
            mockMvc.perform(from(post(LOOKUP.formatted(key))).contentType(MediaType.APPLICATION_JSON).content(BODY))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(from(post(LOOKUP.formatted(key))).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("CORS: the key's origins and the TMS frontend may call it, POST only, no credentials; others may not")
    void corsFollowsTheKey() throws Exception {
        String key = nextKey();
        mockMvc.perform(options(LOOKUP.formatted(key)).header(HttpHeaders.ORIGIN, SHOP)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, SHOP))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
        mockMvc.perform(options(LOOKUP.formatted(key)).header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isOk());
        mockMvc.perform(options(LOOKUP.formatted(key)).header(HttpHeaders.ORIGIN, "https://evil.example.com")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isForbidden());
        mockMvc.perform(options(LOOKUP.formatted(key)).header(HttpHeaders.ORIGIN, SHOP)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "DELETE"))
                .andExpect(status().isForbidden());
        // The shop's origin opens only the widget route, not the tracking link's.
        mockMvc.perform(options("/api/v1/public/tracking/" + "a".repeat(43)).header(HttpHeaders.ORIGIN, SHOP)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden());
    }

    // --- helpers -------------------------------------------------------------------------------------------

    private static String nextKey() {
        return "wk_" + String.format("%024d", KEYS.getAndIncrement());
    }

    private static MockHttpServletRequestBuilder from(MockHttpServletRequestBuilder builder) {
        return at(builder, nextAddress());
    }

    private static MockHttpServletRequestBuilder at(MockHttpServletRequestBuilder builder, String address) {
        return builder.with(request -> {
            request.setRemoteAddr(address);
            return request;
        });
    }

    private static String nextAddress() {
        int n = ADDRESS.getAndIncrement();
        return "192.0." + (n / 250) + "." + (n % 250);
    }

    private static PublicWidgetLookupView found() {
        OffsetDateTime at = OffsetDateTime.of(2026, 11, 30, 11, 0, 0, 0, ZoneOffset.ofHours(-5));
        PublicTrackingView view = new PublicTrackingView("Distribuidora Andina", "TO-000123", "PED-778",
                "Tienda Miraflores", CustomerTrackingStatus.IN_TRANSIT,
                List.of(new PublicTrackingView.Step(StepCode.RECEIVED, StepState.DONE, at.minusDays(1), null)), null,
                "Transportes Rápidos", "•••-123", null, "America/Lima", at.plusMinutes(30), at,
                new PublicTrackingView.Survey(false, false, null));
        return new PublicWidgetLookupView("a".repeat(43), "/t/" + "a".repeat(43), view);
    }
}
