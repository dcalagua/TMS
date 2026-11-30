package com.ebim.tms.intelligence.application.intake;

import com.ebim.tms.masterdata.application.LocationFilter;
import com.ebim.tms.masterdata.application.LocationService;
import com.ebim.tms.masterdata.application.LocationView;
import com.ebim.tms.masterdata.application.MaterialProfileFilter;
import com.ebim.tms.masterdata.application.MaterialProfileService;
import com.ebim.tms.masterdata.application.MaterialProfileView;
import com.ebim.tms.masterdata.domain.LocationRole;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.reference.DestinationLookupPort;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OriginLookupPort;
import com.ebim.tms.shared.security.CompanyScope;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * {@link IntakeMasters} over the masterdata module's own application services and the shared lookup
 * ports - the same reads the order form and the bulk import make, so tenant predicates and RLS apply
 * exactly as there (ADR-035 section 5: {@code intelligence} never touches a module's persistence).
 */
@Component
public class CompanyIntakeMasters {

    private final LocationService locations;
    private final MaterialProfileService materials;
    private final OriginLookupPort originLookup;
    private final DestinationLookupPort destinationLookup;

    public CompanyIntakeMasters(LocationService locations, MaterialProfileService materials,
            OriginLookupPort originLookup, DestinationLookupPort destinationLookup) {
        this.locations = locations;
        this.materials = materials;
        this.originLookup = originLookup;
        this.destinationLookup = destinationLookup;
    }

    /** The masters of the scope's company - nothing else is reachable through what this returns. */
    IntakeMasters forScope(CompanyScope scope) {
        return new IntakeMasters() {
            @Override
            public Map<String, Entry> originsByCode(Collection<String> codes) {
                return byUpperCode(codes.isEmpty() ? Map.of()
                        : originLookup.findActiveByCodesInCompany(codes, scope.companyId()));
            }

            @Override
            public Map<String, Entry> destinationsByCode(Collection<String> codes) {
                return byUpperCode(codes.isEmpty() ? Map.of()
                        : destinationLookup.findActiveByCodesInCompany(codes, scope.companyId()));
            }

            @Override
            public List<Entry> searchOrigins(String term, int limit) {
                return searchLocations(scope, term, LocationRole.ORIGIN, limit);
            }

            @Override
            public List<Entry> searchDestinations(String term, int limit) {
                return searchLocations(scope, term, LocationRole.DESTINATION, limit);
            }

            @Override
            public List<Entry> origins(int limit) {
                return searchLocations(scope, null, LocationRole.ORIGIN, limit);
            }

            @Override
            public Map<String, Entry> materialsByCode(Collection<String> codes) {
                Map<String, Entry> found = new LinkedHashMap<>();
                for (String code : codes) {
                    String wanted = code.trim().toUpperCase(Locale.ROOT);
                    searchMaterialViews(scope, code.trim(), 20).stream()
                            .filter(view -> view.materialCode().toUpperCase(Locale.ROOT).equals(wanted))
                            .findFirst()
                            .ifPresent(view -> found.put(wanted, toEntry(view)));
                }
                return found;
            }

            @Override
            public List<Entry> searchMaterials(String term, int limit) {
                return searchMaterialViews(scope, term, limit).stream().map(CompanyIntakeMasters::toEntry).toList();
            }
        };
    }

    private List<IntakeMasters.Entry> searchLocations(CompanyScope scope, String term, LocationRole role, int limit) {
        List<LocationView> page = locations.list(scope, new LocationFilter(term, null, role, null, true),
                new PageQuery(0, limit, null)).content();
        return page.stream().map(view -> new IntakeMasters.Entry(view.id(), view.code(), view.name())).toList();
    }

    private List<MaterialProfileView> searchMaterialViews(CompanyScope scope, String term, int limit) {
        return materials.list(scope, new MaterialProfileFilter(term), new PageQuery(0, limit, null)).content();
    }

    private static IntakeMasters.Entry toEntry(MaterialProfileView view) {
        return new IntakeMasters.Entry(null, view.materialCode(), view.description());
    }

    private static Map<String, IntakeMasters.Entry> byUpperCode(Map<String, MasterReference> found) {
        Map<String, IntakeMasters.Entry> entries = new LinkedHashMap<>();
        found.values().forEach(reference -> entries.put(reference.code().toUpperCase(Locale.ROOT),
                new IntakeMasters.Entry(reference.id(), reference.code(), reference.name())));
        return entries;
    }
}
