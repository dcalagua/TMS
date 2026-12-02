package com.ebim.tms.planning.application;

import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.reference.GeoPoint;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * The body of «Iniciar viaje» (ADR-044, {@code POST /portal/trips/{tripId}/start}).
 *
 * @param startedAt when the driver tapped the button - the phone's time, kept through the offline queue;
 *     null means now. More than five minutes ahead of the server is refused (the office's rule)
 * @param latitude WGS-84 degrees of the phone, or null (both or neither, as «Llegué»)
 * @param longitude WGS-84 degrees of the phone, or null
 * @param odometerKm the odometer the driver read, in kilometres, or null; kept on the trip
 */
public record PortalTripStartRequest(
        OffsetDateTime startedAt,
        @DecimalMin(value = "-90", message = "latitude must be between -90 and 90")
        @DecimalMax(value = "90", message = "latitude must be between -90 and 90")
        BigDecimal latitude,
        @DecimalMin(value = "-180", message = "longitude must be between -180 and 180")
        @DecimalMax(value = "180", message = "longitude must be between -180 and 180")
        BigDecimal longitude,
        @DecimalMin(value = "0", message = "odometerKm must not be negative")
        @DecimalMax(value = "9999999", message = "odometerKm must be at most 9999999")
        BigDecimal odometerKm) {

    /** Where the phone was, or null. Half a coordinate is refused, as for an arrival. */
    public GeoPoint position() {
        if ((latitude == null) != (longitude == null)) {
            throw new InvalidRequestException("latitude and longitude go together: send both or neither.");
        }
        return latitude == null ? null : GeoPoint.of(latitude, longitude);
    }

    /** The odometer as the column stores it (one decimal), or null. */
    public BigDecimal odometer() {
        return odometerKm == null ? null : odometerKm.setScale(1, java.math.RoundingMode.HALF_UP);
    }
}
