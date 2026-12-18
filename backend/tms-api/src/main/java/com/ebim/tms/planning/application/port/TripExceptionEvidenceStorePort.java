package com.ebim.tms.planning.application.port;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Where incidents' evidence records are kept ({@code tms.trip_exception_evidence}, ADR-020). Implemented in
 * {@code infrastructure} over JDBC.
 */
public interface TripExceptionEvidenceStorePort {

    /** One stored artefact of an incident. No storage key leaves this module's services. */
    record EvidenceRow(UUID id, UUID tripExceptionId, String evidenceType, String storageKey,
            String contentType, long sizeBytes, String checksumSha256, String originalFilename,
            OffsetDateTime uploadedAt) {
    }

    Optional<EvidenceRow> find(UUID companyId, UUID tripExceptionId, UUID evidenceId);

    List<EvidenceRow> forException(UUID companyId, UUID tripExceptionId);

    UUID insert(UUID companyId, UUID tripExceptionId, String evidenceType, String storageKey,
            String contentType, long sizeBytes, String checksumSha256, String originalFilename, UUID uploadedBy);

    /** How many videos each of these incidents carries; incidents with none are absent. */
    Map<UUID, Integer> videoCounts(UUID companyId, Collection<UUID> tripExceptionIds);
}
