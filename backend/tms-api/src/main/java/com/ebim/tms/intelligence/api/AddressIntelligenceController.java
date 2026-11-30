package com.ebim.tms.intelligence.api;

import com.ebim.tms.intelligence.application.addresses.AddressNormalizationView;
import com.ebim.tms.intelligence.application.addresses.AddressNormalizer;
import com.ebim.tms.intelligence.application.addresses.AiGeocodePreviewView;
import com.ebim.tms.intelligence.application.addresses.AiGeocodingService;
import com.ebim.tms.masterdata.application.GeocodePreviewRequest;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * IA-5 (ADR-035 addendum): address normalisation, alone and inside the geocoding preview. Writes
 * nothing - applying a candidate stays the location master's own endpoint.
 */
@RestController
@RequestMapping("${tms.api.base-path}/intelligence/addresses")
@Tag(name = "Intelligence", description = "AI-assisted briefings and explanations (deterministic rules + model narration)")
public class AddressIntelligenceController {

    private final AddressNormalizer normalizer;
    private final AiGeocodingService geocoding;

    public AddressIntelligenceController(AddressNormalizer normalizer, AiGeocodingService geocoding) {
        this.normalizer = normalizer;
        this.geocoding = geocoding;
    }

    @PostMapping("/normalize")
    @PreAuthorize("hasAuthority('intelligence.copilot:read') and hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Split a free-text address into street, number, district, city, region and reference")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public AddressNormalizationView normalize(CompanyScope scope, @Valid @RequestBody GeocodePreviewRequest request) {
        return normalizer.normalize(scope, request);
    }

    /** {@code masterdata.location:manage}, like the plain preview: it spends a geocoder call. */
    @PostMapping("/geocode-preview")
    @PreAuthorize("hasAuthority('intelligence.copilot:read') and hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Geocoding candidates, retrying with the AI-normalised address when the raw one is ambiguous")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public AiGeocodePreviewView geocodePreview(CompanyScope scope, @Valid @RequestBody GeocodePreviewRequest request) {
        return geocoding.preview(scope, request);
    }

    @PostMapping("/locations/{id}/geocode-preview")
    @PreAuthorize("hasAuthority('intelligence.copilot:read') and hasAuthority('masterdata.location:manage')")
    @Operation(summary = "The same preview for a saved location (bulk geocoding's ambiguous rows); writes nothing")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public AiGeocodePreviewView locationGeocodePreview(CompanyScope scope, @PathVariable UUID id) {
        return geocoding.previewLocation(scope, id);
    }
}
