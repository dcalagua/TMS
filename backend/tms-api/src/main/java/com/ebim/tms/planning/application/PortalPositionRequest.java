package com.ebim.tms.planning.application;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * A batch of device positions for one trip on the road (ADR-033 section 3), client-agnostic: the
 * web portal's {@code watchPosition} and the native Android driver app send the same document.
 * Contract: {@code docs/integrations/CARRIER_APP_API_V1.md}.
 *
 * @param source    who measured them: {@code PORTAL_WEB} (default), {@code ANDROID_APP}, or a
 *                  provider slug ({@code ^[a-z0-9][a-z0-9._-]{1,63}$}). A label on the data, never an
 *                  authority - the trip and the carrier come from the session
 * @param positions one to {@value #MAX_POSITIONS} positions, in any order: a backlog sent after an
 *                  offline period may arrive after newer points and is still stored
 */
public record PortalPositionRequest(
        @Size(max = 64) String source,
        @NotEmpty @Size(max = MAX_POSITIONS) List<@Valid @NotNull Point> positions) {

    public static final int MAX_POSITIONS = 200;

    public PortalPositionRequest(List<Point> positions) {
        this(null, positions);
    }

    /**
     * @param recordedAt     when the device measured it, not when it was sent ({@code occurredAt}
     *                       is accepted as an alias)
     * @param accuracyM      the device's radius of uncertainty; a fix worse than 500 m is skipped
     * @param batteryPercent the device's battery, 0-100. Accepted and not stored in V1
     */
    public record Point(
            @NotNull @JsonAlias("occurredAt") OffsetDateTime recordedAt,
            @NotNull @DecimalMin("-90") @DecimalMax("90") @JsonAlias("lat") BigDecimal latitude,
            @NotNull @DecimalMin("-180") @DecimalMax("180") @JsonAlias({"lon", "lng"}) BigDecimal longitude,
            @DecimalMin("0") BigDecimal accuracyM,
            @DecimalMin("0") @DecimalMax("400") BigDecimal speedKph,
            @DecimalMin("0") @DecimalMax("359.99") BigDecimal headingDegrees,
            @DecimalMin("0") @DecimalMax("100") @JsonAlias("battery") BigDecimal batteryPercent) {

        public Point(OffsetDateTime recordedAt, BigDecimal latitude, BigDecimal longitude, BigDecimal accuracyM,
                BigDecimal speedKph, BigDecimal headingDegrees) {
            this(recordedAt, latitude, longitude, accuracyM, speedKph, headingDegrees, null);
        }
    }
}
