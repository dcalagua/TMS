package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.port.TripExceptionEvidenceStorePort;
import com.ebim.tms.planning.application.port.TripExceptionEvidenceStorePort.EvidenceRow;
import com.ebim.tms.planning.application.port.TripExceptionStorePort;
import com.ebim.tms.planning.domain.TripException;
import com.ebim.tms.planning.domain.TripExceptionStatus;
import com.ebim.tms.planning.domain.TripExceptionType;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.storage.EvidenceStoragePort;
import com.ebim.tms.shared.storage.StoredObject;
import com.ebim.tms.shared.storage.StoredObjectContent;
import java.io.IOException;
import java.io.InputStream;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A video of an incident (V88, ADR-020 addendum): the driver films the closed gate, the damaged pallet,
 * the refused load, and the office watches it beside the problem.
 *
 * <p>Attached by {@link PortalExecutionService} in the same transaction as the incident report (or the
 * stop failure that opens one), so the incident and its video are one action, one offline-queue entry
 * and one {@code Idempotency-Key}. Read by the office with {@code planning.trip:read}.
 */
@Service
public class IncidentEvidenceService {

    /** What an incident's artefact is ({@code ck_trip_exception_evidence_type}, V88). */
    public enum IncidentEvidenceType {
        PHOTO,
        VIDEO
    }

    /** One artefact as the office sees it: no URL, no storage key. */
    @DeclaredNullability
    public record IncidentEvidenceView(UUID id, IncidentEvidenceType evidenceType, String contentType, long sizeBytes,
            String checksumSha256, @Nullable String originalFilename, OffsetDateTime uploadedAt) {
    }

    private final TripExceptionStorePort exceptions;
    private final TripExceptionEvidenceStorePort store;
    private final EvidenceStoragePort storage;
    private final VideoEvidenceGate videoGate;
    private final AuditActorProvider actors;

    public IncidentEvidenceService(TripExceptionStorePort exceptions, TripExceptionEvidenceStorePort store,
            EvidenceStoragePort storage, VideoEvidenceGate videoGate, AuditActorProvider actors) {
        this.exceptions = exceptions;
        this.store = store;
        this.storage = storage;
        this.videoGate = videoGate;
        this.actors = actors;
    }

    /** Refuses a video before anything is written: no store, or not a video this system accepts. */
    public EvidenceUpload requireVideo(EvidenceUpload video) {
        if (!storage.isEnabled()) {
            // 400, not 503: no retry will help, and the offline queue must show it rather than resend it.
            throw new InvalidRequestException("This system does not store videos. Report it without the video.");
        }
        return videoGate.sniffed(video);
    }

    /**
     * Attaches an already sniffed video to the open incident of this type on this trip (and stop) - the
     * one the report just opened, or the open one it restated (TripException.restates).
     */
    @Transactional
    public void attachToOpenIncident(CompanyScope scope, UUID tripId, UUID tripStopId, TripExceptionType type,
            EvidenceUpload sniffedVideo) {
        TripException incident = exceptions
                .findByCompanyIdAndTripIdAndExceptionTypeAndStatus(scope.companyId(), tripId, type,
                        TripExceptionStatus.OPEN)
                .stream()
                .filter(candidate -> Objects.equals(candidate.tripStopId(), tripStopId))
                .max(Comparator.comparing(TripException::reportedAt))
                .orElseThrow(() -> new IllegalStateException("the incident just reported is not there"));
        StoredObject stored;
        try (InputStream content = sniffedVideo.content()) {
            stored = storage.store(scope.companyId(), sniffedVideo.contentType(), sniffedVideo.fileName(), content,
                    videoGate.maxBytes());
        } catch (IOException unreadable) {
            throw new InvalidRequestException("The uploaded video could not be read. Try uploading it again.");
        }
        store.insert(scope.companyId(), incident.id(), "VIDEO", stored.storageKey(), sniffedVideo.contentType(),
                stored.sizeBytes(), stored.checksumSha256(), sniffedVideo.fileName(), actors.requireAppUserId());
    }

    @Transactional(readOnly = true)
    public List<IncidentEvidenceView> officeList(CompanyScope scope, UUID tripId, UUID exceptionId) {
        requireOffice(scope);
        requireIncident(scope, tripId, exceptionId);
        return store.forException(scope.companyId(), exceptionId).stream()
                .map(row -> new IncidentEvidenceView(row.id(), IncidentEvidenceType.valueOf(row.evidenceType()),
                        row.contentType(), row.sizeBytes(),
                        row.checksumSha256(), row.originalFilename(), row.uploadedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public DeliveryEvidenceDownload officeDownload(CompanyScope scope, UUID tripId, UUID exceptionId,
            UUID evidenceId) {
        requireOffice(scope);
        requireIncident(scope, tripId, exceptionId);
        EvidenceRow row = store.find(scope.companyId(), exceptionId, evidenceId)
                .orElseThrow(() -> new ResourceNotFoundException("Evidence not found on this incident."));
        StoredObjectContent content = storage.open(scope.companyId(), row.storageKey());
        String extension = row.storageKey().substring(row.storageKey().lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        String name = row.originalFilename() != null ? row.originalFilename()
                : "incidencia-" + row.id() + "." + extension;
        return new DeliveryEvidenceDownload(row.contentType(), name, content.sizeBytes(), content.stream());
    }

    private void requireIncident(CompanyScope scope, UUID tripId, UUID exceptionId) {
        exceptions.findByIdAndCompanyId(exceptionId, scope.companyId())
                .filter(exception -> exception.tripId().equals(tripId))
                .orElseThrow(() -> new ResourceNotFoundException("Incident not found on this trip."));
    }

    private static void requireOffice(CompanyScope scope) {
        if (scope.isCarrierScoped()) {
            throw new AccessDeniedException("This is the office's view of an incident.");
        }
    }
}
