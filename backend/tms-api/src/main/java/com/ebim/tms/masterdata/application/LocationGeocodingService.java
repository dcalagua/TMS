package com.ebim.tms.masterdata.application;

import com.ebim.tms.masterdata.domain.GeocodeDecision;
import com.ebim.tms.masterdata.domain.Location;
import com.ebim.tms.masterdata.domain.Zone;
import com.ebim.tms.masterdata.infrastructure.LocationRepository;
import com.ebim.tms.masterdata.infrastructure.ZoneRepository;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.geocoding.GeoPrecision;
import com.ebim.tms.shared.geocoding.GeocodeCandidate;
import com.ebim.tms.shared.geocoding.GeocodeQuery;
import com.ebim.tms.shared.geocoding.GeocodeResult;
import com.ebim.tms.shared.geocoding.GeocodingPort;
import com.ebim.tms.shared.geocoding.GeocodingProperties;
import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Address to coordinates for the Location master (migration V79, ADR-010 addendum).
 *
 * <ul>
 *   <li>{@link #preview} asks the {@link GeocodingPort} and writes nothing.</li>
 *   <li>{@link #apply} writes the candidate a person chose, as {@code GEOCODED}.</li>
 *   <li>{@link #geocodeMissing} walks one bounded batch of the company's active locations without
 *       coordinates and applies only the answers {@link GeocodeDecision} can defend; the rest are
 *       reported for a person to resolve.</li>
 * </ul>
 *
 * <p><b>No transaction around the network.</b> The bulk job asks the provider outside any
 * transaction and writes each accepted point in a short one of its own: against the public
 * Nominatim a batch takes a second per location, and holding a database connection for that long
 * would starve the pool. A point written is therefore committed even if a later one fails, which is
 * what a person resuming the batch expects. Tenant scoping still applies to every statement: the
 * connection is bound to the caller's company by {@code TenantScopedDataSource} from the security
 * context, whichever transaction asks for it.
 *
 * <p>Every write is audited as an {@code UPDATE} of the location, with {@code geoSource},
 * {@code geoPrecision} and the provider in the metadata - the same verb a geofence uses, because
 * placing a site is a configuration change rather than a new class of decision.
 */
@Service
public class LocationGeocodingService {

    private final LocationRepository locationRepository;
    private final ZoneRepository zoneRepository;
    private final GeocodingPort geocodingPort;
    private final GeocodingProperties properties;
    private final AuditActorProvider auditActorProvider;
    private final AuditRecorder auditRecorder;
    private final Clock clock;
    private final TransactionTemplate readOnly;
    private final TransactionTemplate readWrite;

    public LocationGeocodingService(LocationRepository locationRepository, ZoneRepository zoneRepository,
            GeocodingPort geocodingPort, GeocodingProperties properties, AuditActorProvider auditActorProvider,
            AuditRecorder auditRecorder, Clock clock, PlatformTransactionManager transactionManager) {
        this.locationRepository = locationRepository;
        this.zoneRepository = zoneRepository;
        this.geocodingPort = geocodingPort;
        this.properties = properties;
        this.auditActorProvider = auditActorProvider;
        this.auditRecorder = auditRecorder;
        this.clock = clock;
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
        this.readWrite = new TransactionTemplate(transactionManager);
    }

    /** Candidates for an address, best first. Writes nothing and touches no table. */
    public GeocodePreviewView preview(CompanyScope scope, GeocodePreviewRequest request) {
        GeocodeQuery query = new GeocodeQuery(request.address(), request.district(), request.province(),
                request.department(), request.country());
        if (!geocodingPort.isAvailable()) {
            return new GeocodePreviewView(geocodingPort.providerName(), false, GeocodeResult.Status.UNAVAILABLE,
                    query.freeText(), List.of());
        }
        if (!query.isSearchable()) {
            return new GeocodePreviewView(geocodingPort.providerName(), true, GeocodeResult.Status.NOT_FOUND,
                    query.freeText(), List.of());
        }
        GeocodeResult result = geocodingPort.geocode(query, properties.candidateLimit());
        return new GeocodePreviewView(result.provider(), result.status() != GeocodeResult.Status.UNAVAILABLE,
                result.status(), query.freeText(), result.candidates());
    }

    /** Writes the chosen candidate onto the location, as GEOCODED with its precision. */
    public LocationView apply(CompanyScope scope, UUID id, GeocodeApplyRequest request) {
        return readWrite.execute(status -> {
            Location location = locationRepository.findByIdAndCompanyId(id, scope.companyId())
                    .orElseThrow(() -> new ResourceNotFoundException("Location not found."));
            Location saved = applyPoint(scope, location, request.latitude(), request.longitude(),
                    request.precision(), geocodingPort.providerName(), false);
            Zone zone = saved.zoneId() == null ? null
                    : zoneRepository.findByIdAndCompanyId(saved.zoneId(), scope.companyId()).orElse(null);
            return LocationView.from(saved, zone);
        });
    }

    /** One bounded batch of locations without coordinates; see the class comment. */
    public GeocodeMissingReport geocodeMissing(CompanyScope scope, GeocodeMissingRequest request) {
        String afterCode = request == null || request.afterCode() == null ? "" : request.afterCode().trim();
        if (!geocodingPort.isAvailable()) {
            long remaining = readOnly.execute(status ->
                    locationRepository.countByCompanyIdAndActiveTrueAndLatitudeIsNullAndCodeGreaterThan(
                            scope.companyId(), afterCode));
            return new GeocodeMissingReport(geocodingPort.providerName(), false, 0, 0, 0, 0, List.of(),
                    afterCode.isEmpty() ? null : afterCode, remaining);
        }
        int limit = request == null || request.limit() == null
                ? properties.bulkBatchSize()
                : Math.min(request.limit(), properties.bulkBatchSize());

        List<Candidate> batch = readOnly.execute(status -> locationRepository
                .findByCompanyIdAndActiveTrueAndLatitudeIsNullAndCodeGreaterThanOrderByCodeAsc(
                        scope.companyId(), afterCode, PageRequest.of(0, limit))
                .stream()
                .map(location -> new Candidate(location.id(), location.code(), location.name(),
                        new GeocodeQuery(location.address(), location.district(), location.province(),
                                location.department(), location.country())))
                .toList());

        List<GeocodeMissingReport.Item> items = new ArrayList<>();
        int geocoded = 0;
        int ambiguous = 0;
        int failed = 0;
        String lastExamined = afterCode;
        boolean providerWentAway = false;
        for (Candidate candidate : batch) {
            lastExamined = candidate.code();
            if (!candidate.query().isSearchable()) {
                items.add(item(candidate, GeocodeDecision.Outcome.FAILED, GeocodeDecision.Reason.NO_ADDRESS, null, 0));
                failed++;
                continue;
            }
            GeocodeResult result = geocodingPort.geocode(candidate.query(), properties.candidateLimit());
            GeocodeDecision.Verdict verdict = GeocodeDecision.decide(result);
            if (verdict.outcome() == GeocodeDecision.Outcome.GEOCODED) {
                GeocodeCandidate chosen = verdict.chosen();
                boolean written = Boolean.TRUE.equals(readWrite.execute(status -> locationRepository
                        .findByIdAndCompanyId(candidate.id(), scope.companyId())
                        // Somebody placed it by hand while the batch was running: theirs wins.
                        .filter(location -> !location.hasCoordinates())
                        .map(location -> {
                            applyPoint(scope, location, chosen.latitude(), chosen.longitude(), chosen.precision(),
                                    chosen.provider(), true);
                            return true;
                        })
                        .orElse(false)));
                if (written) {
                    geocoded++;
                }
                items.add(item(candidate, verdict.outcome(), verdict.reason(), chosen, verdict.candidateCount()));
            } else {
                if (verdict.outcome() == GeocodeDecision.Outcome.AMBIGUOUS) {
                    ambiguous++;
                } else {
                    failed++;
                }
                items.add(item(candidate, verdict.outcome(), verdict.reason(), verdict.chosen(),
                        verdict.candidateCount()));
                if (verdict.reason() == GeocodeDecision.Reason.PROVIDER_UNAVAILABLE) {
                    // Every further call would wait out the same timeout. Stop, and let the person
                    // resume from here once the provider is back.
                    providerWentAway = true;
                    break;
                }
            }
        }

        String cursor = lastExamined;
        long remaining = readOnly.execute(status -> locationRepository
                .countByCompanyIdAndActiveTrueAndLatitudeIsNullAndCodeGreaterThan(scope.companyId(), cursor));
        String next = remaining > 0 || providerWentAway ? (cursor.isEmpty() ? null : cursor) : null;
        return new GeocodeMissingReport(geocodingPort.providerName(), !providerWentAway, items.size(), geocoded,
                ambiguous, failed, items, next, remaining);
    }

    private Location applyPoint(CompanyScope scope, Location location, BigDecimal latitude, BigDecimal longitude,
            GeoPrecision precision, String provider, boolean bulk) {
        UUID actorId = auditActorProvider.writerAppUserId();
        location.applyGeocodedPoint(latitude, longitude, precision, OffsetDateTime.now(clock), actorId);
        Location saved = locationRepository.saveAndFlush(location);
        auditRecorder.record(scope, AuditAggregateType.LOCATION, saved.id(), AuditAction.UPDATE, Map.of(
                "code", saved.code(),
                "geoSource", "GEOCODED",
                "geoPrecision", precision.name(),
                "geocodingProvider", provider,
                "geocodingMode", bulk ? "BULK" : "CHOSEN"));
        return saved;
    }

    private static GeocodeMissingReport.Item item(Candidate candidate, GeocodeDecision.Outcome outcome,
            GeocodeDecision.Reason reason, GeocodeCandidate proposal, int count) {
        return new GeocodeMissingReport.Item(candidate.id(), candidate.code(), candidate.name(), outcome, reason,
                proposal, count);
    }

    /** What the batch needs of a location once the read transaction is closed. */
    private record Candidate(UUID id, String code, String name, GeocodeQuery query) {}
}
