package com.ebim.tms.masterdata.application;

import com.ebim.tms.shared.geocoding.GeoPrecision;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * The candidate a person chose (V79, {@code POST /masterdata/locations/{id}/geocode}).
 *
 * <p>The coordinates and precision come back from the client rather than being looked up again:
 * asking the geocoder a second time could answer differently, and what is recorded must be what
 * the person saw on the map.
 */
public record GeocodeApplyRequest(
        @NotNull @DecimalMin(value = "-90", message = "must be between -90 and 90")
        @DecimalMax(value = "90", message = "must be between -90 and 90") BigDecimal latitude,
        @NotNull @DecimalMin(value = "-180", message = "must be between -180 and 180")
        @DecimalMax(value = "180", message = "must be between -180 and 180") BigDecimal longitude,
        @NotNull GeoPrecision precision) {
}
