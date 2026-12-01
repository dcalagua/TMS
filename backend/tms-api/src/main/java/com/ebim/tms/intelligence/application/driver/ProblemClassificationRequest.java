package com.ebim.tms.intelligence.application.driver;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * What the driver told, typed or dictated, and which form it is for.
 *
 * @param stopId the stop the problem is about, or {@code null} for the whole trip. Must be a stop of
 *     the trip (404 otherwise). Required for {@link ProblemContext#STOP_FAILURE} and
 *     {@link ProblemContext#DELIVERY}
 */
public record ProblemClassificationRequest(
        @NotNull(message = "is required") ProblemContext context,
        @NotBlank(message = "is required") @Size(max = 2000, message = "must be at most 2000 characters") String text,
        UUID stopId) {
}
