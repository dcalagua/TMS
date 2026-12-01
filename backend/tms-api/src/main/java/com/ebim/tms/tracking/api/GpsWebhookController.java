package com.ebim.tms.tracking.api;

import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.tracking.application.GpsRelayResult;
import com.ebim.tms.tracking.application.GpsWebhookService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The generic GPS webhook (V85, {@code docs/integrations/GPS_PROVIDERS_V1.md}): any telematics vendor
 * that can forward positions over HTTP posts them here, signed with its connection's secret.
 *
 * <p>Served by {@code GpsWebhookSecurityConfig}'s chain: by the time this runs the signature has been
 * verified, the company bound and the tenant suspension checked. The body is taken as raw bytes - the
 * bytes the signature covered - and parsed with the connection's field mapping.
 */
@RestController
@RequestMapping("/integration/v1/gps")
@Tag(name = "GPS webhook", description = "Positions pushed by a GPS vendor to its connection's URL")
public class GpsWebhookController {

    private final GpsWebhookService service;

    public GpsWebhookController(GpsWebhookService service) {
        this.service = service;
    }

    @PostMapping("/{connectionId}/positions")
    @PreAuthorize("hasAuthority('gps.webhook:push')")
    @Operation(summary = "Push vehicle positions from a GPS vendor",
            description = "Signed: X-TMS-Signature: t=<unix seconds>,v1=<hex HMAC-SHA-256 of \"<t>.<body>\" "
                    + "with the connection's secret>. Body: {\"positions\":[{deviceId, recordedAt, latitude, "
                    + "longitude, speedKph?, headingDegrees?}]} or the vendor's own document read through "
                    + "the connection's field mapping. Answers what became of each position; positions of "
                    + "unmapped devices and of vehicles not on a trip are dropped, never stored. A position "
                    + "never moves a stop or a trip.")
    @Parameter(name = "X-TMS-Signature", in = ParameterIn.HEADER, required = true)
    public GpsRelayResult positions(GpsWebhookService.Caller caller, @PathVariable UUID connectionId,
            @RequestBody byte[] body) {
        if (!caller.connectionId().equals(connectionId)) {
            throw new ResourceNotFoundException("Not found.");
        }
        return service.ingest(caller, body);
    }
}
