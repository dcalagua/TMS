package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.domain.DriverAppVocabulary.LocationProposalStatus;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@code tms.location_position_proposal} (V82). Reads join the location (current coordinates, for the
 * reviewer's comparison), the trip and stop (where it was proposed) and the people involved.
 */
@Repository
public class LocationProposalStore {

    public record ProposalRow(UUID id, UUID locationId, String locationCode, String locationName,
            String locationAddress, BigDecimal currentLatitude, BigDecimal currentLongitude, UUID tripId,
            String shipmentNumber, UUID tripStopId, Integer stopSequence, String proposedByName,
            BigDecimal latitude, BigDecimal longitude, BigDecimal accuracyM, BigDecimal previousLatitude,
            BigDecimal previousLongitude, String note, OffsetDateTime capturedAt, LocationProposalStatus status,
            String reviewedByName, OffsetDateTime reviewedAt, String reviewNote, OffsetDateTime createdAt,
            UUID proposedByAppUserId, String idempotencyKey) {
    }

    public record NewProposal(UUID companyId, UUID locationId, UUID tripId, UUID tripStopId, UUID proposedBy,
            BigDecimal latitude, BigDecimal longitude, BigDecimal accuracyM, BigDecimal previousLatitude,
            BigDecimal previousLongitude, String note, OffsetDateTime capturedAt, String idempotencyKey) {
    }

    private static final String COLUMNS = """
            SELECT p.id, p.location_id, l.code AS location_code, l.name AS location_name, l.address AS location_address,
                   l.latitude AS current_latitude, l.longitude AS current_longitude, p.trip_id, t.shipment_number,
                   p.trip_stop_id, s.sequence AS stop_sequence, pu.full_name AS proposed_by_name, p.latitude,
                   p.longitude, p.accuracy_m, p.previous_latitude, p.previous_longitude, p.note, p.captured_at,
                   p.status, ru.full_name AS reviewed_by_name, p.reviewed_at, p.review_note, p.created_at,
                   p.proposed_by_app_user_id, p.idempotency_key
              FROM tms.location_position_proposal p
              JOIN tms.location l ON l.id = p.location_id AND l.company_id = p.company_id
              JOIN tms.trip t ON t.id = p.trip_id AND t.company_id = p.company_id
              LEFT JOIN tms.trip_stop s ON s.id = p.trip_stop_id
              LEFT JOIN tms.app_user pu ON pu.id = p.proposed_by_app_user_id
              LEFT JOIN tms.app_user ru ON ru.id = p.reviewed_by_app_user_id
            """;

    private final JdbcClient jdbc;

    public LocationProposalStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<ProposalRow> list(UUID companyId, LocationProposalStatus status, int limit) {
        return jdbc.sql(COLUMNS + """
                 WHERE p.company_id = :companyId AND (CAST(:status AS text) IS NULL OR p.status = :status)
                 ORDER BY p.created_at DESC
                 LIMIT :limit
                """)
                .param("companyId", companyId).param("status", status == null ? null : status.name())
                .param("limit", limit)
                .query(LocationProposalStore::row)
                .list();
    }

    public List<ProposalRow> forTrip(UUID companyId, UUID tripId) {
        return jdbc.sql(COLUMNS + " WHERE p.company_id = :companyId AND p.trip_id = :tripId ORDER BY p.created_at")
                .param("companyId", companyId).param("tripId", tripId)
                .query(LocationProposalStore::row)
                .list();
    }

    public Optional<ProposalRow> find(UUID companyId, UUID id) {
        return jdbc.sql(COLUMNS + " WHERE p.company_id = :companyId AND p.id = :id")
                .param("companyId", companyId).param("id", id)
                .query(LocationProposalStore::row)
                .optional();
    }

    /** Takes the row lock, so two reviewers deciding the same proposal at once serialise. */
    public Optional<LocationProposalStatus> lockStatus(UUID companyId, UUID id) {
        return jdbc.sql("""
                SELECT status FROM tms.location_position_proposal
                 WHERE company_id = :companyId AND id = :id
                 FOR UPDATE
                """)
                .param("companyId", companyId).param("id", id)
                .query(String.class)
                .optional()
                .map(LocationProposalStatus::valueOf);
    }

    public Optional<ProposalRow> findByKey(UUID companyId, UUID userId, String key) {
        return jdbc.sql(COLUMNS + """
                 WHERE p.company_id = :companyId AND p.proposed_by_app_user_id = :userId AND p.idempotency_key = :key
                """)
                .param("companyId", companyId).param("userId", userId).param("key", key)
                .query(LocationProposalStore::row)
                .optional();
    }

    public UUID insert(NewProposal proposal) {
        return jdbc.sql("""
                INSERT INTO tms.location_position_proposal (company_id, location_id, trip_id, trip_stop_id,
                    proposed_by_app_user_id, latitude, longitude, accuracy_m, previous_latitude, previous_longitude,
                    note, captured_at, idempotency_key)
                VALUES (:companyId, :locationId, :tripId, :stopId, :proposedBy, :latitude, :longitude, :accuracy,
                    :previousLatitude, :previousLongitude, :note, :capturedAt, :key)
                RETURNING id
                """)
                .param("companyId", proposal.companyId()).param("locationId", proposal.locationId())
                .param("tripId", proposal.tripId()).param("stopId", proposal.tripStopId())
                .param("proposedBy", proposal.proposedBy()).param("latitude", proposal.latitude())
                .param("longitude", proposal.longitude()).param("accuracy", proposal.accuracyM())
                .param("previousLatitude", proposal.previousLatitude())
                .param("previousLongitude", proposal.previousLongitude()).param("note", proposal.note())
                .param("capturedAt", proposal.capturedAt()).param("key", proposal.idempotencyKey())
                .query(UUID.class)
                .single();
    }

    public void review(UUID companyId, UUID id, LocationProposalStatus status, UUID reviewer, OffsetDateTime at,
            String note) {
        jdbc.sql("""
                UPDATE tms.location_position_proposal
                   SET status = :status, reviewed_by_app_user_id = :reviewer, reviewed_at = :at, review_note = :note
                 WHERE company_id = :companyId AND id = :id AND status = 'PENDING'
                """)
                .param("status", status.name()).param("reviewer", reviewer).param("at", at).param("note", note)
                .param("companyId", companyId).param("id", id)
                .update();
    }

    private static ProposalRow row(ResultSet rs, int row) throws SQLException {
        int sequence = rs.getInt("stop_sequence");
        Integer stopSequence = rs.wasNull() ? null : sequence;
        return new ProposalRow(rs.getObject("id", UUID.class), rs.getObject("location_id", UUID.class),
                rs.getString("location_code"), rs.getString("location_name"), rs.getString("location_address"),
                rs.getBigDecimal("current_latitude"), rs.getBigDecimal("current_longitude"),
                rs.getObject("trip_id", UUID.class), rs.getString("shipment_number"),
                rs.getObject("trip_stop_id", UUID.class), stopSequence, rs.getString("proposed_by_name"),
                rs.getBigDecimal("latitude"), rs.getBigDecimal("longitude"), rs.getBigDecimal("accuracy_m"),
                rs.getBigDecimal("previous_latitude"), rs.getBigDecimal("previous_longitude"), rs.getString("note"),
                rs.getObject("captured_at", OffsetDateTime.class),
                LocationProposalStatus.valueOf(rs.getString("status")), rs.getString("reviewed_by_name"),
                rs.getObject("reviewed_at", OffsetDateTime.class), rs.getString("review_note"),
                rs.getObject("created_at", OffsetDateTime.class), rs.getObject("proposed_by_app_user_id", UUID.class),
                rs.getString("idempotency_key"));
    }
}
