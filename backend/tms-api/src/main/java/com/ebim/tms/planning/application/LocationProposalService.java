package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.port.LocationProposalStorePort;
import com.ebim.tms.planning.application.port.LocationProposalStorePort.NewProposal;
import com.ebim.tms.planning.application.port.LocationProposalStorePort.ProposalRow;
import com.ebim.tms.planning.application.port.TripStorePort;
import com.ebim.tms.planning.domain.DriverAppVocabulary.LocationProposalStatus;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripStop;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.IdempotencyConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.LocationCoordinatesPort;
import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "The customer is really here" (migration V82, ADR-018 addendum): a driver proposes the position of a
 * stop's location from the phone, and the office decides.
 *
 * <p><b>A proposal moves nothing.</b> It is kept PENDING with the position, the phone's accuracy and
 * where the master said the place was; only {@link #approve} - an office user with
 * {@code masterdata.location:manage} - writes {@code tms.location}, through
 * {@link LocationCoordinatesPort}, which audits it. ADR-007's rule holds: a position informs a person.
 */
@Service
public class LocationProposalService {

    static final int MAX_NOTE = 500;
    static final int MAX_LIST = 200;

    @DeclaredNullability
    public record LocationProposalView(UUID id, UUID locationId, String locationCode, String locationName,
            @Nullable String locationAddress, @Nullable BigDecimal currentLatitude,
            @Nullable BigDecimal currentLongitude, UUID tripId, String shipmentNumber, UUID tripStopId,
            @Nullable Integer stopSequence, @Nullable String proposedByName, BigDecimal latitude,
            BigDecimal longitude, @Nullable BigDecimal accuracyM, @Nullable BigDecimal previousLatitude,
            @Nullable BigDecimal previousLongitude, @Nullable Integer distanceFromCurrentM, @Nullable String note,
            OffsetDateTime capturedAt, LocationProposalStatus status, @Nullable String reviewedByName,
            @Nullable OffsetDateTime reviewedAt, @Nullable String reviewNote, OffsetDateTime createdAt) {
    }

    /** What the driver sends from a stop. */
    public record ProposalCommand(BigDecimal latitude, BigDecimal longitude, BigDecimal accuracyM, String note,
            OffsetDateTime capturedAt) {
    }

    private final PortalTripService portal;
    private final TripStorePort trips;
    private final LocationProposalStorePort proposals;
    private final LocationCoordinatesPort locations;
    private final AuditActorProvider actors;
    private final Clock clock;

    public LocationProposalService(PortalTripService portal, TripStorePort trips, LocationProposalStorePort proposals,
            LocationCoordinatesPort locations, AuditActorProvider actors, Clock clock) {
        this.portal = portal;
        this.trips = trips;
        this.proposals = proposals;
        this.locations = locations;
        this.actors = actors;
        this.clock = clock;
    }

    // --- carrier (portal) ------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<LocationProposalView> portalList(CompanyScope scope, UUID tripId) {
        portal.visibleTrip(scope, tripId);
        return proposals.forTrip(scope.companyId(), tripId).stream().map(LocationProposalService::view).toList();
    }

    @Transactional
    public LocationProposalView portalPropose(CompanyScope scope, UUID tripId, UUID stopId, String idempotencyKey,
            ProposalCommand command) {
        PortalTripService.requireCarrier(scope);
        String key = TripMessageService.requireKey(idempotencyKey);
        UUID actorId = actors.requireAppUserId();
        portal.visibleTrip(scope, tripId);
        Trip trip = trips.findByIdAndCompanyIdForUpdate(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));

        var previous = proposals.findByKey(scope.companyId(), actorId, key);
        if (previous.isPresent()) {
            if (!previous.get().tripStopId().equals(stopId)) {
                throw new IdempotencyConflictException(
                        "This Idempotency-Key was already used for another proposal. Send this one with a new key.");
            }
            return view(previous.get());
        }

        TripStop stop = trip.stops().stream().filter(candidate -> candidate.id().equals(stopId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Stop not found on this trip."));
        BigDecimal latitude = requireCoordinate("latitude", command.latitude(), 90);
        BigDecimal longitude = requireCoordinate("longitude", command.longitude(), 180);
        BigDecimal accuracy = command.accuracyM();
        if (accuracy != null && accuracy.signum() < 0) {
            throw new InvalidRequestException("accuracyM cannot be negative.");
        }
        if (accuracy != null) {
            accuracy = accuracy.min(new BigDecimal("9999999")).setScale(1, RoundingMode.HALF_UP);
        }
        String note = command.note() == null || command.note().isBlank() ? null : command.note().strip();
        if (note != null && note.length() > MAX_NOTE) {
            throw new InvalidRequestException("note must be at most " + MAX_NOTE + " characters.");
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        OffsetDateTime capturedAt = command.capturedAt() == null || command.capturedAt().isAfter(now)
                ? now : command.capturedAt();

        var current = locations.find(scope.companyId(), stop.destinationId())
                .orElseThrow(() -> new ResourceNotFoundException("The stop's location was not found."));
        UUID id = proposals.insert(new NewProposal(scope.companyId(), current.id(), tripId, stopId, actorId,
                latitude, longitude, accuracy, current.latitude(), current.longitude(), note, capturedAt, key));
        return view(proposals.find(scope.companyId(), id).orElseThrow());
    }

    // --- office ----------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<LocationProposalView> list(CompanyScope scope, LocationProposalStatus status) {
        TripMessageService.requireOffice(scope);
        return proposals.list(scope.companyId(), status, MAX_LIST).stream().map(LocationProposalService::view).toList();
    }

    /** Applies the proposed position to the location, in this transaction, and records who decided. */
    @Transactional
    public LocationProposalView approve(CompanyScope scope, UUID id, String reviewNote) {
        TripMessageService.requireOffice(scope);
        ProposalRow proposal = requirePending(scope, id);
        String note = reviewNote(reviewNote);
        locations.correct(scope, proposal.locationId(), proposal.latitude(), proposal.longitude(), proposal.id());
        proposals.review(scope.companyId(), id, LocationProposalStatus.APPROVED, actors.requireAppUserId(),
                OffsetDateTime.now(clock), note);
        return view(proposals.find(scope.companyId(), id).orElseThrow());
    }

    @Transactional
    public LocationProposalView reject(CompanyScope scope, UUID id, String reviewNote) {
        TripMessageService.requireOffice(scope);
        requirePending(scope, id);
        proposals.review(scope.companyId(), id, LocationProposalStatus.REJECTED, actors.requireAppUserId(),
                OffsetDateTime.now(clock), reviewNote(reviewNote));
        return view(proposals.find(scope.companyId(), id).orElseThrow());
    }

    private ProposalRow requirePending(CompanyScope scope, UUID id) {
        LocationProposalStatus status = proposals.lockStatus(scope.companyId(), id)
                .orElseThrow(() -> new ResourceNotFoundException("Proposal not found."));
        if (status != LocationProposalStatus.PENDING) {
            throw new ConflictException("This proposal was already " + status + ".");
        }
        return proposals.find(scope.companyId(), id).orElseThrow();
    }

    private static String reviewNote(String note) {
        String trimmed = note == null || note.isBlank() ? null : note.strip();
        if (trimmed != null && trimmed.length() > MAX_NOTE) {
            throw new InvalidRequestException("note must be at most " + MAX_NOTE + " characters.");
        }
        return trimmed;
    }

    private static BigDecimal requireCoordinate(String field, BigDecimal value, int bound) {
        if (value == null) {
            throw new InvalidRequestException(field + " is required.");
        }
        if (value.abs().compareTo(BigDecimal.valueOf(bound)) > 0) {
            throw new InvalidRequestException(field + " must be between -" + bound + " and " + bound + ".");
        }
        return value.setScale(6, RoundingMode.HALF_UP);
    }

    static LocationProposalView view(ProposalRow row) {
        Integer distance = row.currentLatitude() == null || row.currentLongitude() == null ? null
                : (int) Math.round(metresBetween(row.currentLatitude().doubleValue(), row.currentLongitude().doubleValue(),
                        row.latitude().doubleValue(), row.longitude().doubleValue()));
        return new LocationProposalView(row.id(), row.locationId(), row.locationCode(), row.locationName(),
                row.locationAddress(), row.currentLatitude(), row.currentLongitude(), row.tripId(), row.shipmentNumber(),
                row.tripStopId(), row.stopSequence(), row.proposedByName(), row.latitude(), row.longitude(),
                row.accuracyM(), row.previousLatitude(), row.previousLongitude(), distance, row.note(),
                row.capturedAt(), row.status(), row.reviewedByName(), row.reviewedAt(), row.reviewNote(),
                row.createdAt());
    }

    /** Great-circle distance (haversine), metres. Enough to tell a reviewer "40 m" from "4 km". */
    static double metresBetween(double lat1, double lon1, double lat2, double lon2) {
        double earth = 6_371_008.8;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * earth * Math.asin(Math.min(1, Math.sqrt(a)));
    }
}
