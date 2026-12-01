package com.ebim.tms.masterdata.api;

import com.ebim.tms.masterdata.application.EligibilityView;
import com.ebim.tms.masterdata.application.LocationEligibilityService;
import com.ebim.tms.masterdata.application.LocationFilter;
import com.ebim.tms.masterdata.application.LocationFrequencyDateRangeRequest;
import com.ebim.tms.masterdata.application.LocationFrequencyRequest;
import com.ebim.tms.masterdata.application.LocationFrequencyService;
import com.ebim.tms.masterdata.application.LocationFrequencyView;
import com.ebim.tms.masterdata.application.GeofenceRequest;
import com.ebim.tms.masterdata.application.GeocodeApplyRequest;
import com.ebim.tms.masterdata.application.GeocodeMissingReport;
import com.ebim.tms.masterdata.application.GeocodeMissingRequest;
import com.ebim.tms.masterdata.application.GeocodePreviewRequest;
import com.ebim.tms.masterdata.application.GeocodePreviewView;
import com.ebim.tms.masterdata.application.LocationGeocodingService;
import com.ebim.tms.masterdata.application.LocationRequest;
import com.ebim.tms.masterdata.application.LocationService;
import com.ebim.tms.masterdata.application.LocationView;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Company-scoped CRUD for the Location master - the one physical-place API. The
 * {@link CompanyScope} parameter is only ever supplied by the framework once
 * {@code CompanyScopeFilter} has validated {@code X-Company-Id} against an active membership.
 *
 * <p>There is no delete endpoint. Locations are deactivated, never removed - the same rule the
 * other masters follow, and here it is also a hard requirement: {@code route},
 * {@code route_stop}, {@code transport_order}, {@code planning_run} and {@code trip_stop}
 * reference this table with {@code ON DELETE RESTRICT}.
 *
 * <p>There is no {@code /masterdata/origins} or {@code /masterdata/destinations} endpoint. An
 * origin is a location holding the {@code ORIGIN} role and a destination one holding
 * {@code DESTINATION}, so both screens are this endpoint with {@code ?role=} - see
 * {@code docs/domain/LOCATIONS.md}.
 */
@RestController
@RequestMapping("${tms.api.base-path}/masterdata/locations")
@Tag(name = "Locations", description = "Canonical physical places: stores, warehouses, plants, hubs and delivery points")
public class LocationController {

    private final LocationService locationService;
    private final LocationFrequencyService locationFrequencyService;
    private final LocationEligibilityService locationEligibilityService;
    private final LocationGeocodingService locationGeocodingService;

    public LocationController(LocationService locationService, LocationFrequencyService locationFrequencyService,
            LocationEligibilityService locationEligibilityService, LocationGeocodingService locationGeocodingService) {
        this.locationService = locationService;
        this.locationFrequencyService = locationFrequencyService;
        this.locationEligibilityService = locationEligibilityService;
        this.locationGeocodingService = locationGeocodingService;
    }

    /**
     * Candidates for an address (migration V79, ADR-010 addendum). Writes nothing.
     *
     * <p>Gated by {@code masterdata.location:manage} rather than {@code :read}: it exists to set a
     * location's coordinates, and it spends a call against an external service with a usage policy,
     * which is not something a read-only role should be able to trigger in a loop. With geocoding
     * off it answers {@code available=false} rather than an error.
     */
    @PostMapping("/geocode-preview")
    @PreAuthorize("hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Look up an address and return candidate coordinates; writes nothing")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public GeocodePreviewView geocodePreview(CompanyScope scope, @Valid @RequestBody GeocodePreviewRequest request) {
        return locationGeocodingService.preview(scope, request);
    }

    /** Applies the candidate a person chose: coordinates, GEOCODED and its precision (V79). Audited. */
    @PostMapping("/{id}/geocode")
    @PreAuthorize("hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Apply a chosen geocoding candidate to a location")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public LocationView geocode(CompanyScope scope, @PathVariable UUID id,
            @Valid @RequestBody GeocodeApplyRequest request) {
        return locationGeocodingService.apply(scope, id, request);
    }

    /**
     * Geocodes one bounded batch of this company's active locations that have no coordinates
     * (V79). Applies only unambiguous street-or-better matches; reports the rest. Audited per
     * location written. Resume with the report's {@code nextAfterCode}.
     */
    @PostMapping("/geocode-missing")
    @PreAuthorize("hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Geocode a bounded batch of locations without coordinates and report the outcome")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public GeocodeMissingReport geocodeMissing(CompanyScope scope,
            @Valid @RequestBody(required = false) GeocodeMissingRequest request) {
        return locationGeocodingService.geocodeMissing(scope, request);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('masterdata.location:read')")
    @Operation(summary = "List locations, filtered and paginated within the selected company")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public PageResponse<LocationView> list(
            CompanyScope scope, @ModelAttribute LocationFilter filter, @ModelAttribute PageQuery pageQuery) {
        return locationService.list(scope, filter, pageQuery);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('masterdata.location:read')")
    @Operation(summary = "Get one location")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public LocationView get(CompanyScope scope, @PathVariable UUID id) {
        return locationService.get(scope, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Create a location, together with the origin/destination projections its roles imply")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public LocationView create(CompanyScope scope, @Valid @RequestBody LocationRequest request) {
        return locationService.create(scope, request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Update a location and its projections")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public LocationView update(
            CompanyScope scope, @PathVariable UUID id, @Valid @RequestBody LocationRequest request) {
        return locationService.update(scope, id, request);
    }

    /**
     * Sets or clears this place's geofence (migration V43, ADR-011).
     *
     * <p>Its own endpoint rather than a field on the update body, because a geofence is configured
     * once when a site is set up and an address correction should not re-send a radius nobody
     * looked at. A null {@code radiusMetres} clears it.
     *
     * <p><b>What this does not do.</b> ADR-007 still holds: a position inside this circle informs a
     * person and moves no lifecycle. There is no transition this enables, and the arrival a
     * dispatcher records is still entered by a person.
     */
    @PutMapping("/{id}/geofence")
    @PreAuthorize("hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Set or clear the circle around this location; null clears it")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public LocationView setGeofence(
            CompanyScope scope, @PathVariable UUID id, @Valid @RequestBody GeofenceRequest request) {
        return locationService.setGeofence(scope, id, request.radiusMetres());
    }

    @PostMapping("/{id}/activate")
    @PreAuthorize("hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Reactivate a location and its projections")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public LocationView activate(CompanyScope scope, @PathVariable UUID id) {
        return locationService.activate(scope, id);
    }

    @PostMapping("/{id}/deactivate")
    @PreAuthorize("hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Deactivate a location and its projections")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public LocationView deactivate(CompanyScope scope, @PathVariable UUID id) {
        return locationService.deactivate(scope, id);
    }

    @GetMapping("/{id}/frequencies")
    @PreAuthorize("hasAuthority('masterdata.location:read')")
    @Operation(summary = "List a location's service-frequency (calendar) associations")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public List<LocationFrequencyView> listFrequencies(CompanyScope scope, @PathVariable UUID id) {
        return locationFrequencyService.list(scope, id);
    }

    @PostMapping("/{id}/frequencies")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Associate a frequency (service calendar) with a location")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public LocationFrequencyView createFrequency(
            CompanyScope scope, @PathVariable UUID id, @Valid @RequestBody LocationFrequencyRequest request) {
        return locationFrequencyService.create(scope, id, request);
    }

    @PutMapping("/{id}/frequencies/{associationId}")
    @PreAuthorize("hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Update the effective date range of a location's frequency association")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public LocationFrequencyView updateFrequency(CompanyScope scope, @PathVariable UUID id,
            @PathVariable UUID associationId, @Valid @RequestBody LocationFrequencyDateRangeRequest request) {
        return locationFrequencyService.update(scope, id, associationId, request);
    }

    @PostMapping("/{id}/frequencies/{associationId}/activate")
    @PreAuthorize("hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Reactivate a location's frequency association")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public LocationFrequencyView activateFrequency(
            CompanyScope scope, @PathVariable UUID id, @PathVariable UUID associationId) {
        return locationFrequencyService.activate(scope, id, associationId);
    }

    @PostMapping("/{id}/frequencies/{associationId}/deactivate")
    @PreAuthorize("hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Pause a location's frequency association without losing its date range")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public LocationFrequencyView deactivateFrequency(
            CompanyScope scope, @PathVariable UUID id, @PathVariable UUID associationId) {
        return locationFrequencyService.deactivate(scope, id, associationId);
    }

    @DeleteMapping("/{id}/frequencies/{associationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('masterdata.location:manage')")
    @Operation(summary = "Remove a location's frequency association")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public void deleteFrequency(CompanyScope scope, @PathVariable UUID id, @PathVariable UUID associationId) {
        locationFrequencyService.delete(scope, id, associationId);
    }

    @GetMapping("/{id}/eligibility")
    @PreAuthorize("hasAuthority('masterdata.location:read')")
    @Operation(summary = "Evaluate whether a location can be serviced/dispatched on a given date")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public EligibilityView eligibility(CompanyScope scope, @PathVariable UUID id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return locationEligibilityService.evaluate(scope, id, date);
    }
}
