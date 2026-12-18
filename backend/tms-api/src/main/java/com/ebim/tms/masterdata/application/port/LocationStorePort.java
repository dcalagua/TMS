package com.ebim.tms.masterdata.application.port;

import com.ebim.tms.masterdata.application.LocationFilter;
import com.ebim.tms.masterdata.domain.Location;
import com.ebim.tms.masterdata.domain.LocationRole;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.geocoding.GeoPrecision;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where locations are kept ({@code tms.location}). Implemented in {@code infrastructure} over the JPA
 * repository; the method names are the repository's on purpose, so the query each one runs is obvious from
 * the call site.
 */
public interface LocationStorePort {

    /**
     * Active locations whose point is only as fine as one of {@code precisions} (V79) - a district or
     * a region centre, which cannot order two stops in it. For the AI hub's insights.
     */
    long countByCompanyIdAndActiveTrueAndGeoPrecisionIn(UUID companyId,
            Collection<com.ebim.tms.shared.geocoding.GeoPrecision> precisions);

    long countByCompanyIdAndActiveTrueAndLatitudeIsNull(UUID companyId);

    long countByCompanyIdAndActiveTrueAndLatitudeIsNullAndCodeGreaterThan(UUID companyId, String afterCode);

    boolean existsByCompanyIdAndCode(UUID companyId, String code);

    boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id);

    /**
     * The external identity guard behind {@code uq_location_external}. Checked in the service so
     * a duplicate is a readable 409 rather than a constraint violation translated into a generic
     * conflict, with the unique index as the race backstop.
     */
    boolean existsByCompanyIdAndExternalSystemAndExternalReference(UUID companyId, String externalSystem,
            String externalReference);

    boolean existsByCompanyIdAndExternalSystemAndExternalReferenceAndIdNot(UUID companyId, String externalSystem,
            String externalReference, UUID id);

    /**  The fallback identity for a payload that carries no external reference. */
    Optional<Location> findByCompanyIdAndCode(UUID companyId, String code);

    /**
     * Which of a bulk import file's codes this company already holds, resolved once for the whole
     * file rather than once per row - see {@code LocationImportService}.
     */
    List<Location> findByCompanyIdAndCodeIn(UUID companyId, Collection<String> codes);

    /**
     * Resolves the row a sending system's own key names, for the inbound integration upsert. The
     * pair is unique per company ({@code uq_location_external}), so at most one row can match.
     */
    Optional<Location> findByCompanyIdAndExternalSystemAndExternalReference(UUID companyId, String externalSystem,
            String externalReference);

    Optional<Location> findByIdAndCompanyId(UUID id, UUID companyId);

    /**
     * Batched resolution of already-persisted references for display, active or not and
     * <em>role or not</em>. An order whose destination later lost the DESTINATION role must keep
     * rendering the place it was actually sent to; hiding it would be rewriting history to match
     * today's master data. Validation of a <em>new</em> assignment is the role-aware finder
     * below, never this one.
     */
    List<Location> findByIdInAndCompanyId(Collection<UUID> ids, UUID companyId);

    /**
     * The guard behind every new origin/destination assignment: the location exists, belongs to
     * this company, is active, and holds the role the caller needs it for.
     */
    Optional<Location> findUsableAs(UUID id, UUID companyId, LocationRole role);

    /**
     * The same guard for a whole set of ids at once - a route's stop list, validated in one
     * query rather than one per stop. Ids that fail any of the four conditions are simply
     * absent, which is how the caller names the offending one back to the operator.
     */
    List<Location> findUsableAsByIds(Collection<UUID> ids, UUID companyId, LocationRole role);

    List<Location> findAllById(Iterable<UUID> ids);

    Location save(Location entity);

    List<Location> saveAll(Iterable<Location> entities);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    Location saveAndFlush(Location entity);

    void flush();

    /**
     * The next {@code limit} of this company's active locations without coordinates, in code order after
     * {@code afterCode} (V79, bulk geocoding). Keyset rather than offset, so a batch whose locations stay
     * unresolved does not make the next batch examine them again.
     */
    List<Location> findByCompanyIdAndActiveTrueAndLatitudeIsNullAndCodeGreaterThanOrderByCodeAsc(UUID companyId,
            String afterCode, int limit);

    /** The first {@code limit} active locations without coordinates, in code order (AI hub insights). */
    List<Location> findByCompanyIdAndActiveTrueAndLatitudeIsNullOrderByCodeAsc(UUID companyId, int limit);

    /** The first {@code limit} active locations whose point is only as fine as one of {@code precisions}. */
    List<Location> findByCompanyIdAndActiveTrueAndGeoPrecisionInOrderByCodeAsc(UUID companyId,
            Collection<GeoPrecision> precisions, int limit);

    /**
     * One page of the company's locations that match the filter, in the order given. The order is the
     * service's decision (its sortable properties and default); the store only runs it.
     */
    PageResponse<Location> findPage(UUID companyId, LocationFilter filter, List<SortTerm> order, int page, int size);
}
