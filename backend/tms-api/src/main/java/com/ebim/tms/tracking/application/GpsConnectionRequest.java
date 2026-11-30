package com.ebim.tms.tracking.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;

/**
 * Create or edit a GPS vendor connection (V85).
 *
 * @param provider {@code GEOTAB}, {@code WIALON} or {@code GENERIC_WEBHOOK}; fixed after creation
 * @param sourceSlug the label positions carry ({@code tracking_position.provider}); defaults to
 *     {@code geotab}, {@code wialon} or {@code gps-webhook}, and a generic connection usually names its
 *     vendor ({@code sitrack}, {@code wisetrack}) so the live map can say which GPS it was
 * @param endpointUrl the Geotab server or the Wialon host; ignored for the generic webhook
 * @param credentials WRITE-ONLY. Geotab: {@code database}, {@code userName}, {@code password}; Wialon:
 *     {@code token}. On an edit, absent or empty keeps the stored credential. Never returned.
 * @param fieldMapping generic webhook only, see {@link GpsFieldMapping}
 */
public record GpsConnectionRequest(
        String provider,
        @NotBlank @Size(max = 80) String displayName,
        Boolean enabled,
        @Size(max = 64) String sourceSlug,
        @Size(max = 300) String endpointUrl,
        @Size(max = 120) String accountLabel,
        Integer pollIntervalSeconds,
        Map<String, String> fieldMapping,
        Map<String, String> credentials) {

    @Override
    public String toString() {
        return "GpsConnectionRequest[provider=" + provider + ", displayName=" + displayName + "]";
    }
}
