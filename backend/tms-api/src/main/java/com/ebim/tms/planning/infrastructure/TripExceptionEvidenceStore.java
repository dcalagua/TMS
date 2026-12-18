package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.port.TripExceptionEvidenceStorePort;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@code tms.trip_exception_evidence} (V88): the videos attached to a trip incident. Every statement
 * names the company; the carrier boundary is the caller's and the V88 RESTRICTIVE policy's, again.
 * Append-only - the database withholds UPDATE and DELETE.
 */
@Repository
public class TripExceptionEvidenceStore implements TripExceptionEvidenceStorePort {

    private static final String COLUMNS = """
            SELECT id, trip_exception_id, evidence_type, storage_key, content_type, size_bytes, checksum_sha256,
                   original_filename, uploaded_at
              FROM tms.trip_exception_evidence
            """;

    private final JdbcClient jdbc;

    public TripExceptionEvidenceStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UUID insert(UUID companyId, UUID tripExceptionId, String evidenceType, String storageKey,
            String contentType, long sizeBytes, String checksumSha256, String originalFilename, UUID uploadedBy) {
        return jdbc.sql("""
                        INSERT INTO tms.trip_exception_evidence (company_id, trip_exception_id, evidence_type,
                            storage_key, content_type, size_bytes, checksum_sha256, original_filename, uploaded_by)
                        VALUES (:companyId, :exceptionId, :type, :key, :contentType, :size, :checksum, :fileName,
                            :uploadedBy)
                        RETURNING id
                        """)
                .param("companyId", companyId).param("exceptionId", tripExceptionId).param("type", evidenceType)
                .param("key", storageKey).param("contentType", contentType).param("size", sizeBytes)
                .param("checksum", checksumSha256).param("fileName", originalFilename)
                .param("uploadedBy", uploadedBy)
                .query(UUID.class)
                .single();
    }

    @Override
    public List<EvidenceRow> forException(UUID companyId, UUID tripExceptionId) {
        return jdbc.sql(COLUMNS + " WHERE company_id = :companyId AND trip_exception_id = :exceptionId"
                        + " ORDER BY uploaded_at, id")
                .param("companyId", companyId).param("exceptionId", tripExceptionId)
                .query(TripExceptionEvidenceStore::row)
                .list();
    }

    @Override
    public Optional<EvidenceRow> find(UUID companyId, UUID tripExceptionId, UUID evidenceId) {
        return jdbc.sql(COLUMNS + " WHERE company_id = :companyId AND trip_exception_id = :exceptionId AND id = :id")
                .param("companyId", companyId).param("exceptionId", tripExceptionId).param("id", evidenceId)
                .query(TripExceptionEvidenceStore::row)
                .optional();
    }

    /** How many videos each of these incidents carries; incidents with none are absent. */
    @Override
    public Map<UUID, Integer> videoCounts(UUID companyId, Collection<UUID> tripExceptionIds) {
        Map<UUID, Integer> counts = new HashMap<>();
        if (tripExceptionIds.isEmpty()) {
            return counts;
        }
        jdbc.sql("""
                        SELECT trip_exception_id, count(*) AS videos FROM tms.trip_exception_evidence
                         WHERE company_id = :companyId AND trip_exception_id IN (:ids) AND evidence_type = 'VIDEO'
                         GROUP BY trip_exception_id
                        """)
                .param("companyId", companyId).param("ids", List.copyOf(tripExceptionIds))
                .query((rs, n) -> counts.put(rs.getObject("trip_exception_id", UUID.class), rs.getInt("videos")))
                .list();
        return counts;
    }

    private static EvidenceRow row(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new EvidenceRow(rs.getObject("id", UUID.class), rs.getObject("trip_exception_id", UUID.class),
                rs.getString("evidence_type"), rs.getString("storage_key"), rs.getString("content_type"),
                rs.getLong("size_bytes"), rs.getString("checksum_sha256"), rs.getString("original_filename"),
                rs.getObject("uploaded_at", OffsetDateTime.class));
    }
}
