package com.ebim.tms.shared.reference;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * One stored position of a trip, as the live fleet map reads it (ADR-033). The subset of
 * {@code tms.tracking_position} a map needs: where, when, how fast, and which feed said so.
 *
 * @param provider the feed's slug ({@code carrier-portal}, {@code demo-simulator}, a telematics
 *                 vendor's) - a label on the data, never an authority (V29)
 */
public record ReportedPosition(
        UUID tripId,
        OffsetDateTime occurredAt,
        BigDecimal latitude,
        BigDecimal longitude,
        BigDecimal speedKph,
        BigDecimal headingDegrees,
        String provider) {
}
