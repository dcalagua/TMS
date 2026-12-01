package com.ebim.tms.masterdata.application;

import com.ebim.tms.masterdata.domain.Location;
import com.ebim.tms.masterdata.infrastructure.LocationRepository;
import com.ebim.tms.shared.geocoding.GeoPrecision;
import com.ebim.tms.shared.security.CompanyScope;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Which active locations a planner cannot trust on a map (V79): no coordinates at all, or a point
 * only as fine as a district or a region. Read for the AI hub's insights feed (ADR-035 addendum),
 * where each one offers «Normalizar con IA» (IA-5) on the locations screen. Read-only and
 * company-scoped; {@code intelligence} calls this service, never the repository.
 */
@Service
public class LocationGeocodingAttentionService {

    /** The precisions that cannot order two stops in the same district. */
    static final Set<GeoPrecision> IMPRECISE = Set.of(GeoPrecision.LOCALITY, GeoPrecision.REGION);

    private final LocationRepository locationRepository;

    public LocationGeocodingAttentionService(LocationRepository locationRepository) {
        this.locationRepository = locationRepository;
    }

    /**
     * @param missingCoordinates active locations with no point
     * @param imprecise active locations whose point is a district or region centre
     * @param items the first few of each, missing first
     */
    public record GeocodingAttentionView(long missingCoordinates, long imprecise, List<Item> items) {

        public GeocodingAttentionView {
            items = List.copyOf(items);
        }
    }

    /** @param issue {@code MISSING_COORDINATES} or {@code IMPRECISE} */
    public record Item(UUID locationId, String code, String name, String issue, GeoPrecision precision) {
    }

    @Transactional(readOnly = true)
    public GeocodingAttentionView attention(CompanyScope scope, int limit) {
        int size = Math.max(1, Math.min(limit, 20));
        UUID companyId = scope.companyId();
        long missing = locationRepository.countByCompanyIdAndActiveTrueAndLatitudeIsNull(companyId);
        long imprecise = locationRepository.countByCompanyIdAndActiveTrueAndGeoPrecisionIn(companyId, IMPRECISE);
        List<Item> items = new ArrayList<>();
        if (missing > 0) {
            for (Location location : locationRepository.findByCompanyIdAndActiveTrueAndLatitudeIsNullOrderByCodeAsc(
                    companyId, PageRequest.of(0, size))) {
                items.add(new Item(location.id(), location.code(), location.name(), "MISSING_COORDINATES", null));
            }
        }
        if (imprecise > 0 && items.size() < size) {
            for (Location location : locationRepository.findByCompanyIdAndActiveTrueAndGeoPrecisionInOrderByCodeAsc(
                    companyId, IMPRECISE, PageRequest.of(0, size - items.size()))) {
                items.add(new Item(location.id(), location.code(), location.name(), "IMPRECISE",
                        location.geoPrecision()));
            }
        }
        return new GeocodingAttentionView(missing, imprecise, items);
    }
}
