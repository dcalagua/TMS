package com.ebim.tms.orders.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.orders.application.PublicSurveyView;
import com.ebim.tms.orders.application.PublicTrackingService;
import com.ebim.tms.orders.application.PublicTrackingView;
import com.ebim.tms.orders.application.TrackingLinkProperties;
import com.ebim.tms.orders.application.TrackingWidgetLookupService;
import com.ebim.tms.orders.application.TrackingWidgetProperties;
import com.ebim.tms.orders.domain.CustomerTrackingStatus;
import com.ebim.tms.orders.domain.TrackingTimeline.StepCode;
import com.ebim.tms.orders.domain.TrackingTimeline.StepState;
import com.ebim.tms.orders.domain.TrackingToken;
import com.ebim.tms.shared.api.ApiExceptionHandler;
import com.ebim.tms.shared.api.ApiExceptionResponder;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.config.ApplicationConfig;
import com.ebim.tms.shared.security.PublicApiPaths;
import com.ebim.tms.shared.security.PublicTrackingSecurityConfig;
import com.ebim.tms.shared.security.SecurityConfig;
import com.ebim.tms.shared.security.SecurityTestConfiguration;
import com.ebim.tms.shared.security.TestJwts;
import com.ebim.tms.shared.security.TestPrincipals;
import com.ebim.tms.shared.security.TmsAccessDeniedHandler;
import com.ebim.tms.shared.security.TmsAuthenticationEntryPoint;
import com.ebim.tms.shared.security.TmsJwtAuthenticationConverter;
import com.ebim.tms.shared.security.TmsSecurityProperties;
import com.ebim.tms.shared.web.WebConfig;
import com.jayway.jsonpath.JsonPath;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The anonymous chain of ADR-029 (T6, T7, T10, T11), through the real filter chains with the service
 * mocked: what is served, what is not, with which headers, and when the brakes engage. Needs no Docker.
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
    "tms.tracking-links.rate-limit.requests-per-minute=5",
    "tms.tracking-links.rate-limit.misses-per-ten-minutes=3",
    "tms.tracking-links.rate-limit.views-per-link-per-minute=4"
})
@ActiveProfiles("test")
class PublicTrackingSecurityTest {

    private static final String PUBLIC = "/api/v1/public/tracking/";
    private static final AtomicInteger ADDRESS = new AtomicInteger(1);

    /** Everything the page may receive - and nothing else. A new key here is a disclosure decision. */
    private static final Set<String> TOP_LEVEL_KEYS = Set.of("companyName", "orderNumber", "reference",
            "destinationName", "status", "timeline", "arrivalWindow", "carrierName", "vehiclePlate",
            "proofOfDelivery", "timeZone", "expiresAt", "generatedAt",
            // V80, ADR-029 addendum: whether the page may ask for a rating - the stars only, never the comment.
            "survey");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PublicTrackingService service;

    /** The widget lookup (V86) shares the controller; its own chain tests are TrackingWidgetSecurityTest. */
    @MockitoBean
    private TrackingWidgetLookupService widgetLookups;

    // --- the survey route (V80, ADR-029 addendum) -------------------------------------------------

    @Test
    @DisplayName("the survey POST is served anonymously: 201 for a new rating, 200 for a repeat, no-store")
    void surveyIsServed() throws Exception {
        String token = TrackingToken.generate().value();
        OffsetDateTime at = OffsetDateTime.of(2026, 12, 1, 10, 0, 0, 0, ZoneOffset.ofHours(-5));
        when(service.submitSurvey(org.mockito.ArgumentMatchers.eq(token), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new PublicSurveyView(5, "Muy puntuales", at, false))
                .thenReturn(new PublicSurveyView(5, "Muy puntuales", at, true));

        mockMvc.perform(from(post(PUBLIC + token + "/survey"))
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"rating\":5,\"comment\":\"Muy puntuales\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(jsonPath("$.rating").value(5))
                .andExpect(jsonPath("$.alreadySubmitted").value(false));
        mockMvc.perform(from(post(PUBLIC + token + "/survey"))
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"rating\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alreadySubmitted").value(true));
    }

    @Test
    @DisplayName("a survey outside 1-5 or with a comment over 500 characters is a 400, before the service is asked")
    void surveyIsValidated() throws Exception {
        String token = TrackingToken.generate().value();
        for (String body : List.of("{\"rating\":0}", "{\"rating\":6}", "{}",
                "{\"rating\":4,\"comment\":\"" + "x".repeat(501) + "\"}")) {
            mockMvc.perform(from(post(PUBLIC + token + "/survey"))
                            .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
        }
        verify(service, never()).submitSurvey(anyString(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("security review NS-01: an oversized anonymous body is 413 before any converter or service sees it")
    void oversizedAnonymousBodiesAreRefused() throws Exception {
        String token = TrackingToken.generate().value();
        String huge = "{\"rating\":4,\"comment\":\"" + "x".repeat(20_000) + "\"}";
        mockMvc.perform(from(post(PUBLIC + token + "/survey"))
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(huge))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("payload-too-large"));
        mockMvc.perform(from(post(PUBLIC + "widget/wk_" + "a".repeat(24) + "/lookup"))
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"orderNumber\":\"" + "9".repeat(20_000) + "\",\"verification\":\"1234\"}"))
                .andExpect(status().isPayloadTooLarge());
        verify(service, never()).submitSurvey(anyString(), org.mockito.ArgumentMatchers.any());
        verify(widgetLookups, never()).lookup(anyString(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("a refused survey is the same 404 as a dead link, counts as a miss, and only POST is open")
    void surveyRefusalsLookLikeADeadLink() throws Exception {
        String address = nextAddress();
        String token = TrackingToken.generate().value();
        when(service.submitSurvey(anyString(), org.mockito.ArgumentMatchers.any()))
                .thenThrow(new ResourceNotFoundException("gone"));
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(at(post(PUBLIC + token + "/survey"), address)
                            .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                            .content("{\"rating\":3}"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("resource-not-found"));
        }
        // Three misses brake the address, exactly as three dead links do.
        mockMvc.perform(at(post(PUBLIC + token + "/survey"), address)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"rating\":3}"))
                .andExpect(status().isTooManyRequests());
        // The survey path takes no other verb, and no deeper path.
        for (MockHttpServletRequestBuilder request : List.of(get(PUBLIC + token + "/survey"),
                put(PUBLIC + token + "/survey"), delete(PUBLIC + token + "/survey"),
                post(PUBLIC + token + "/survey/extra"), post(PUBLIC + token + "/rating"))) {
            mockMvc.perform(from(request))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("resource-not-found"));
        }
    }

    @Test
    @DisplayName("a valid token is served anonymously, no-store, noindex, no-referrer, and with exactly the published keys")
    void servesTheProjection() throws Exception {
        String token = TrackingToken.generate().value();
        when(service.view(token)).thenReturn(view());

        String body = mockMvc.perform(from(get(PUBLIC + token)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(header().string("X-Robots-Tag", "noindex, nofollow"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andReturn().getResponse().getContentAsString();

        Map<String, Object> json = JsonPath.read(body, "$");
        assertThat(json.keySet()).containsExactlyInAnyOrderElementsOf(TOP_LEVEL_KEYS);
        assertThat(((Map<String, Object>) JsonPath.read(body, "$.timeline[0]")).keySet())
                .containsExactlyInAnyOrder("code", "state", "at", "outcome");
        assertThat(((Map<String, Object>) JsonPath.read(body, "$.arrivalWindow")).keySet())
                .containsExactlyInAnyOrder("from", "to", "basis");
        assertThat(((Map<String, Object>) JsonPath.read(body, "$.proofOfDelivery")).keySet())
                .containsExactlyInAnyOrder("receiverName", "deliveredAt");
        assertThat(body.toLowerCase()).doesNotContain("\"id\"", "price", "amount", "cost", "weight",
                "address", "driver", "phone", "document", "companyid", "orderid");
    }

    @Test
    @DisplayName("an Authorization header on the public path is not even read: garbage neither helps nor hurts")
    void bearerIsIgnored() throws Exception {
        String token = TrackingToken.generate().value();
        when(service.view(token)).thenReturn(view());

        mockMvc.perform(from(get(PUBLIC + token)).header(HttpHeaders.AUTHORIZATION, "Bearer not.a.jwt"))
                .andExpect(status().isOk());
        mockMvc.perform(from(get(PUBLIC + token))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwts.forgedFor(TestPrincipals.PLANNER_AUTH_USER)))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("unknown and malformed tokens get the same 404 - the body tells nothing apart")
    void sameNotFound() throws Exception {
        String unknown = TrackingToken.generate().value();
        when(service.view(anyString())).thenThrow(new ResourceNotFoundException(
                "This tracking link does not exist or is no longer available."));

        String a = mockMvc.perform(from(get(PUBLIC + unknown))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("resource-not-found"))
                .andReturn().getResponse().getContentAsString();
        String b = mockMvc.perform(from(get(PUBLIC + "short"))).andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        for (String field : List.of("$.code", "$.title", "$.detail", "$.status", "$.type")) {
            Object first = JsonPath.read(a, field);
            Object second = JsonPath.read(b, field);
            assertThat(first).as(field).isEqualTo(second);
        }
    }

    @Test
    @DisplayName("nothing else under /public is served: other methods, other paths and deeper paths are 404")
    void exposesNothingElse() throws Exception {
        String token = TrackingToken.generate().value();
        for (MockHttpServletRequestBuilder request : List.of(post(PUBLIC + token), put(PUBLIC + token),
                patch(PUBLIC + token), delete(PUBLIC + token), get("/api/v1/public/tracking"),
                get("/api/v1/public/tracking/"), get("/api/v1/public/tracking/" + token + "/extra"),
                get("/api/v1/public/orders"), get("/api/v1/public/"), post("/api/v1/public/tracking"))) {
            mockMvc.perform(from(request))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("resource-not-found"));
        }
        verify(service, never()).view(anyString());
    }

    @Test
    @DisplayName("a tracking token is not a credential anywhere else: the business API still answers 401")
    void tokenOpensNothingElse() throws Exception {
        String token = TrackingToken.generate().value();
        mockMvc.perform(from(get("/api/v1/orders/" + java.util.UUID.randomUUID() + "/tracking-links"))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(from(get("/api/v1/me")).param("token", token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("an address over its per-minute quota gets 429 with Retry-After, before the service is asked")
    void perAddressLimit() throws Exception {
        String address = nextAddress();
        when(service.view(anyString())).thenReturn(view());
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(at(get(PUBLIC + TrackingToken.generate().value()), address)).andExpect(status().isOk());
        }
        mockMvc.perform(at(get(PUBLIC + TrackingToken.generate().value()), address))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("rate-limited"))
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
    }

    @Test
    @DisplayName("three wrong tokens and the address is refused even with a good one: enumeration stops")
    void missesBlock() throws Exception {
        String address = nextAddress();
        String good = TrackingToken.generate().value();
        when(service.view(anyString())).thenThrow(new ResourceNotFoundException("gone"));
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(at(get(PUBLIC + TrackingToken.generate().value()), address))
                    .andExpect(status().isNotFound());
        }
        mockMvc.perform(at(get(PUBLIC + good), address))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
        mockMvc.perform(at(get(PUBLIC + good), nextAddress()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("one link has a ceiling of its own, whichever addresses open it")
    void perLinkLimit() throws Exception {
        String token = TrackingToken.generate().value();
        when(service.view(token)).thenReturn(view());
        for (int i = 0; i < 4; i++) {
            mockMvc.perform(at(get(PUBLIC + token), nextAddress())).andExpect(status().isOk());
        }
        mockMvc.perform(at(get(PUBLIC + token), nextAddress())).andExpect(status().isTooManyRequests());
    }

    // --- the delivery receipt PDF (V93, ADR-041 section 3, ADR-029 addendum 3) -------------------------

    @Test
    @DisplayName("the receipt PDF is served anonymously as an attachment, no-store, noindex, no-referrer")
    void receiptIsServed() throws Exception {
        String token = TrackingToken.generate().value();
        byte[] pdf = "%PDF-1.7 fake".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        when(service.receipt(token)).thenReturn(
                new com.ebim.tms.orders.application.PublicTrackingProjector.ReceiptFile("constancia-PED-1.pdf", pdf));

        byte[] body = mockMvc.perform(from(get(PUBLIC + token + "/proof-of-delivery")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/pdf"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.containsString("attachment")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.containsString("constancia-PED-1.pdf")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(header().string("X-Robots-Tag", "noindex, nofollow"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(body).isEqualTo(pdf);
        // A bearer token neither helps nor hurts here either.
        mockMvc.perform(from(get(PUBLIC + token + "/proof-of-delivery"))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer not.a.jwt"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("a refused receipt is the page's 404, counts as a miss, and only GET is open on the path")
    void receiptRefusalsLookLikeADeadLink() throws Exception {
        String address = nextAddress();
        String token = TrackingToken.generate().value();
        when(service.receipt(anyString())).thenThrow(new ResourceNotFoundException(
                "This tracking link does not exist or is no longer available."));
        when(service.view(anyString())).thenThrow(new ResourceNotFoundException(
                "This tracking link does not exist or is no longer available."));

        String receipt = mockMvc.perform(at(get(PUBLIC + token + "/proof-of-delivery"), address))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("resource-not-found"))
                .andReturn().getResponse().getContentAsString();
        String page = mockMvc.perform(from(get(PUBLIC + TrackingToken.generate().value())))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
        for (String field : List.of("$.code", "$.title", "$.detail", "$.status", "$.type")) {
            Object first = JsonPath.read(receipt, field);
            Object second = JsonPath.read(page, field);
            assertThat(first).as(field).isEqualTo(second);
        }
        // A malformed token is the same 404.
        mockMvc.perform(at(get(PUBLIC + "short/proof-of-delivery"), address)).andExpect(status().isNotFound());
        mockMvc.perform(at(get(PUBLIC + TrackingToken.generate().value() + "/proof-of-delivery"), address))
                .andExpect(status().isNotFound());
        // Three misses brake the address, as on the page.
        mockMvc.perform(at(get(PUBLIC + token + "/proof-of-delivery"), address))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
        // No other verb, no deeper path.
        for (MockHttpServletRequestBuilder request : List.of(post(PUBLIC + token + "/proof-of-delivery"),
                put(PUBLIC + token + "/proof-of-delivery"), delete(PUBLIC + token + "/proof-of-delivery"),
                get(PUBLIC + token + "/proof-of-delivery/extra"), get(PUBLIC + token + "/receipt"))) {
            mockMvc.perform(from(request))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("resource-not-found"));
        }
    }

    @Test
    @DisplayName("an address over its quota gets 429 on the receipt before anything is rendered")
    void receiptIsRateLimited() throws Exception {
        String address = nextAddress();
        when(service.receipt(anyString())).thenReturn(
                new com.ebim.tms.orders.application.PublicTrackingProjector.ReceiptFile("c.pdf", new byte[] {1}));
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(at(get(PUBLIC + TrackingToken.generate().value() + "/proof-of-delivery"), address))
                    .andExpect(status().isOk());
        }
        String throttled = TrackingToken.generate().value();
        mockMvc.perform(at(get(PUBLIC + throttled + "/proof-of-delivery"), address))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("rate-limited"));
        verify(service, never()).receipt(throttled);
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
        return "203.0." + (n / 250) + "." + (n % 250);
    }

    private static PublicTrackingView view() {
        OffsetDateTime at = OffsetDateTime.of(2026, 10, 22, 11, 32, 0, 0, ZoneOffset.ofHours(-5));
        return new PublicTrackingView("PLAPASA", "SO-2026-10045", "PED-778", "Tienda Norte",
                CustomerTrackingStatus.DELIVERED,
                List.of(new PublicTrackingView.Step(StepCode.RECEIVED, StepState.DONE, at.minusDays(1), null),
                        new PublicTrackingView.Step(StepCode.OUTCOME, StepState.DONE, at,
                        CustomerTrackingStatus.DELIVERED)),
                new PublicTrackingView.ArrivalWindow(at.minusHours(1), at, PublicTrackingView.ArrivalBasis.ESTIMATE),
                "Transportes Andinos", "•••-123",
                new PublicTrackingView.ProofOfDelivery("María L.", at),
                "America/Guayaquil", at.plusDays(7), at, new PublicTrackingView.Survey(true, false, null));
    }
}
