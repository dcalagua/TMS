package com.ebim.tms.orders.api;

import com.ebim.tms.orders.application.PublicSurveyRequest;
import com.ebim.tms.orders.application.PublicSurveyView;
import com.ebim.tms.orders.application.PublicTrackingProjector;
import com.ebim.tms.orders.application.PublicTrackingService;
import com.ebim.tms.orders.application.PublicTrackingView;
import com.ebim.tms.orders.application.PublicWidgetLookupRequest;
import com.ebim.tms.orders.application.PublicWidgetLookupView;
import com.ebim.tms.orders.application.TrackingWidgetLookupService;
import com.ebim.tms.orders.application.TrackingWidgetProperties;
import com.ebim.tms.orders.domain.TrackingToken;
import com.ebim.tms.orders.domain.TrackingWidget;
import com.ebim.tms.shared.api.RateLimitedException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The customer tracking link, read anonymously (migration V74, ADR-029).
 *
 * <p><b>The one business endpoint with no {@code @PreAuthorize}</b>, listed as such in
 * {@code EndpointContractTest}. It is served by {@code PublicTrackingSecurityConfig}, a chain that reads no
 * bearer token and permits exactly this {@code GET}; the token in the path is the whole credential, and it
 * names one order of one company. What it returns is {@link PublicTrackingView} and nothing else.
 *
 * <p>Order of the checks: the rate limits first (no database work for a throttled caller), then the
 * service, whose every refusal is the same 404 - and each of those counts as a miss for the address.
 */
@RestController
@RequestMapping("${tms.api.base-path}/public/tracking")
@Tag(name = "Public tracking", description = "Anonymous, read-only view of one order through its tracking link")
public class PublicTrackingController {

    private final PublicTrackingService service;
    private final PublicTrackingRateLimiter rateLimiter;
    private final TrackingWidgetLookupService widgetLookups;
    private final TrackingWidgetRateLimiter widgetRateLimiter;
    private final Duration widgetMinimumResponseTime;

    public PublicTrackingController(PublicTrackingService service, PublicTrackingRateLimiter rateLimiter,
            TrackingWidgetLookupService widgetLookups, TrackingWidgetRateLimiter widgetRateLimiter,
            TrackingWidgetProperties widgetProperties) {
        this.service = service;
        this.rateLimiter = rateLimiter;
        this.widgetLookups = widgetLookups;
        this.widgetRateLimiter = widgetRateLimiter;
        this.widgetMinimumResponseTime = widgetProperties.minimumResponseTime();
    }

    @GetMapping("/{token}")
    @Operation(summary = "What a customer sees through a tracking link",
            description = "No authentication: the token is the credential. Unknown, malformed, expired and revoked "
                    + "links all answer the same 404. Rate limited per client address (429 with Retry-After).")
    public ResponseEntity<PublicTrackingView> view(@PathVariable String token, HttpServletRequest request) {
        String client = request.getRemoteAddr();
        // A malformed token gets a key of its own rather than its own text: an attacker's garbage must not
        // become thousands of per-token windows.
        String tokenKey = TrackingToken.isWellFormed(token) ? TrackingToken.hashOf(token) : "malformed";
        long wait = rateLimiter.admit(client, tokenKey);
        if (wait > 0) {
            throw new RateLimitedException(wait);
        }
        try {
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .body(service.view(token));
        } catch (ResourceNotFoundException miss) {
            rateLimiter.recordMiss(client);
            throw miss;
        }
    }

    /**
     * The «Constancia de entrega» as a PDF (V93, ADR-041 section 3, ADR-029 addendum 3): the same token,
     * the same limits and the same 404 for every refusal as the page - and for an order not handed over
     * yet. {@code attachment}, {@code no-store}, named after the order number. Rendering costs more than a
     * JSON read, so a throttled caller is refused before anything is read.
     */
    @GetMapping("/{token}/proof-of-delivery")
    @Operation(summary = "Download the delivery receipt (PDF) of the order behind a tracking link",
            description = "No authentication: the token is the credential. 404 for an unknown, expired or revoked "
                    + "link and for an order not delivered yet. Rate limited per client address (429).")
    public ResponseEntity<byte[]> proofOfDelivery(@PathVariable String token, HttpServletRequest request) {
        String client = request.getRemoteAddr();
        String tokenKey = TrackingToken.isWellFormed(token) ? TrackingToken.hashOf(token) : "malformed";
        long wait = rateLimiter.admit(client, tokenKey);
        if (wait > 0) {
            throw new RateLimitedException(wait);
        }
        try {
            PublicTrackingProjector.ReceiptFile file = service.receipt(token);
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                            .filename(file.fileName(), StandardCharsets.UTF_8).build().toString())
                    .contentType(MediaType.APPLICATION_PDF)
                    .contentLength(file.content().length)
                    .cacheControl(CacheControl.noStore())
                    .body(file.content());
        } catch (ResourceNotFoundException miss) {
            rateLimiter.recordMiss(client);
            throw miss;
        }
    }

    /**
     * The delivery survey (V80, ADR-029 addendum): the one write of the anonymous area. Same token, same
     * limits and the same 404 for every refusal as the read - plus "not rateable yet" and "tenant
     * suspended", which are indistinguishable from a dead link. Idempotent: one survey per order; a second
     * submission answers {@code 200} with the first instead of {@code 201}.
     */
    @PostMapping("/{token}/survey")
    @Operation(summary = "Rate the delivery of the order behind a tracking link",
            description = "No authentication: the token is the credential. One rating (1-5) and an optional "
                    + "comment (max 500) per order; a repeat answers 200 with what is on file. Every refusal is "
                    + "404. Rate limited per client address (429 with Retry-After).")
    public ResponseEntity<PublicSurveyView> survey(@PathVariable String token,
            @Valid @RequestBody PublicSurveyRequest body, HttpServletRequest request) {
        String client = request.getRemoteAddr();
        String tokenKey = TrackingToken.isWellFormed(token) ? TrackingToken.hashOf(token) : "malformed";
        long wait = rateLimiter.admit(client, tokenKey);
        if (wait > 0) {
            throw new RateLimitedException(wait);
        }
        try {
            PublicSurveyView written = service.submitSurvey(token, body);
            return ResponseEntity.status(written.alreadySubmitted() ? HttpStatus.OK : HttpStatus.CREATED)
                    .cacheControl(CacheControl.noStore())
                    .body(written);
        } catch (ResourceNotFoundException miss) {
            rateLimiter.recordMiss(client);
            throw miss;
        }
    }

    /**
     * The tracking widget lookup (V86, ADR-029 addendum 2): an order number and the last four digits of the
     * consignee's phone, typed on the shipper's website, for a short-lived tracking link and its view.
     *
     * <p>Limits first (per address, per address's misses, per key), then the service. Every refusal is the
     * same 404, and every answer - found or not - takes at least {@code minimum-response-time}, so neither
     * the shape nor the time of an answer says whether the order exists, the digits were close or the order
     * is locked.
     */
    @PostMapping("/widget/{widgetKey}/lookup")
    @Operation(summary = "Look an order up from the tracking widget on the shipper's website",
            description = "No authentication: the widget key is public, the order number and the last four digits "
                    + "of the consignee's phone are the proof. Every refusal is 404. Rate limited per client address "
                    + "and per widget key (429 with Retry-After); an order locks after repeated wrong digits.")
    public ResponseEntity<PublicWidgetLookupView> widgetLookup(@PathVariable String widgetKey,
            @RequestBody(required = false) PublicWidgetLookupRequest body, HttpServletRequest request) {
        long started = System.nanoTime();
        String client = request.getRemoteAddr();
        // A malformed key shares one window, for the token's reason: garbage must not become many windows.
        long wait = widgetRateLimiter.admit(client, TrackingWidget.isWellFormedKey(widgetKey) ? widgetKey : "malformed");
        if (wait > 0) {
            throw new RateLimitedException(wait);
        }
        try {
            PublicWidgetLookupView found = widgetLookups.lookup(widgetKey, body, request.getHeader(HttpHeaders.ORIGIN));
            holdUntilFloor(started);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(found);
        } catch (ResourceNotFoundException miss) {
            widgetRateLimiter.recordMiss(client);
            holdUntilFloor(started);
            throw miss;
        }
    }

    /** Waits out what is left of the minimum response time. Bounded: the limits above admit few callers. */
    private void holdUntilFloor(long startedNanos) {
        long remaining = widgetMinimumResponseTime.toNanos() - (System.nanoTime() - startedNanos);
        if (remaining <= 0) {
            return;
        }
        try {
            Thread.sleep(Duration.ofNanos(remaining));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
