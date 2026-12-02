package com.ebim.tms.planning.infrastructure;

import java.math.BigDecimal;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@code tms.stop_sequence_proposal} (V97, ADR-045): a driver's proposed order for the pending stops of
 * a trip on the road, in a company whose {@code driver_stop_reorder} is {@code APPROVAL}. Every statement
 * names the company; the carrier and driver boundary is the caller's ({@code PortalTripService.visibleTrip})
 * and the V97 RESTRICTIVE policy's, again.
 */
@Repository
public class StopSequenceProposalStore {

    /** The lifecycle of a proposal. One {@link #PENDING} per trip at most (a partial unique index). */
    public enum Status {
        PENDING,
        APPROVED,
        REJECTED,
        /** The driver sent a newer proposal for the same trip. */
        SUPERSEDED
    }

    /** One stored proposal, with the names of the people on it for display. */
    public record ProposalRow(UUID id, UUID tripId, long tripVersion, List<UUID> stopIds, Status status,
            UUID proposedBy, String proposedByName, BigDecimal distanceKmBefore, BigDecimal distanceKmAfter,
            Integer windowViolationsBefore, Integer windowViolationsAfter, UUID decidedBy, String decidedByName,
            OffsetDateTime decidedAt, String decisionReason, OffsetDateTime createdAt) {
    }

    /** What a new proposal is made of. */
    public record NewProposal(UUID companyId, UUID tripId, long tripVersion, List<UUID> stopIds, UUID proposedBy,
            BigDecimal distanceKmBefore, BigDecimal distanceKmAfter, Integer windowViolationsBefore,
            Integer windowViolationsAfter) {
    }

    private static final String COLUMNS = """
            SELECT p.id, p.trip_id, p.trip_version, p.stop_ids, p.status, p.proposed_by,
                   proposer.full_name AS proposed_by_name, p.distance_km_before, p.distance_km_after,
                   p.window_violations_before, p.window_violations_after, p.decided_by,
                   decider.full_name AS decided_by_name, p.decided_at, p.decision_reason, p.created_at
              FROM tms.stop_sequence_proposal p
              LEFT JOIN tms.app_user proposer ON proposer.id = p.proposed_by
              LEFT JOIN tms.app_user decider ON decider.id = p.decided_by
            """;

    private final JdbcClient jdbc;

    public StopSequenceProposalStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public UUID insert(NewProposal proposal) {
        return jdbc.sql("""
                INSERT INTO tms.stop_sequence_proposal (company_id, trip_id, trip_version, stop_ids, proposed_by,
                    distance_km_before, distance_km_after, window_violations_before, window_violations_after)
                VALUES (:companyId, :tripId, :tripVersion, CAST(:stopIds AS uuid[]), :proposedBy, :kmBefore, :kmAfter,
                    :violationsBefore, :violationsAfter)
                RETURNING id
                """)
                .param("companyId", proposal.companyId())
                .param("tripId", proposal.tripId())
                .param("tripVersion", proposal.tripVersion())
                .param("stopIds", arrayLiteral(proposal.stopIds()))
                .param("proposedBy", proposal.proposedBy())
                .param("kmBefore", proposal.distanceKmBefore())
                .param("kmAfter", proposal.distanceKmAfter())
                .param("violationsBefore", proposal.windowViolationsBefore())
                .param("violationsAfter", proposal.windowViolationsAfter())
                .query(UUID.class)
                .single();
    }

    /** Closes the trip's open proposal, if any, because the driver sent a newer one. @return rows closed */
    public int supersedePending(UUID companyId, UUID tripId, OffsetDateTime at) {
        return jdbc.sql("""
                UPDATE tms.stop_sequence_proposal
                   SET status = 'SUPERSEDED', decided_at = :at
                 WHERE company_id = :companyId AND trip_id = :tripId AND status = 'PENDING'
                """)
                .param("companyId", companyId).param("tripId", tripId).param("at", at)
                .update();
    }

    /** Records the office's decision on a pending proposal. @return rows changed (0: it was not pending) */
    public int decide(UUID companyId, UUID proposalId, Status status, UUID decidedBy, OffsetDateTime at,
            String reason) {
        return jdbc.sql("""
                UPDATE tms.stop_sequence_proposal
                   SET status = :status, decided_by = :decidedBy, decided_at = :at, decision_reason = :reason
                 WHERE company_id = :companyId AND id = :id AND status = 'PENDING'
                """)
                .param("status", status.name()).param("decidedBy", decidedBy).param("at", at)
                .param("reason", reason).param("companyId", companyId).param("id", proposalId)
                .update();
    }

    public Optional<ProposalRow> find(UUID companyId, UUID tripId, UUID proposalId) {
        return jdbc.sql(COLUMNS + " WHERE p.company_id = :companyId AND p.trip_id = :tripId AND p.id = :id")
                .param("companyId", companyId).param("tripId", tripId).param("id", proposalId)
                .query(StopSequenceProposalStore::row)
                .optional();
    }

    public Optional<ProposalRow> pending(UUID companyId, UUID tripId) {
        return jdbc.sql(COLUMNS + " WHERE p.company_id = :companyId AND p.trip_id = :tripId AND p.status = 'PENDING'")
                .param("companyId", companyId).param("tripId", tripId)
                .query(StopSequenceProposalStore::row)
                .optional();
    }

    /** The newest proposal of the trip, whatever its status - what the driver last heard about. */
    public Optional<ProposalRow> latest(UUID companyId, UUID tripId) {
        return jdbc.sql(COLUMNS + """
                 WHERE p.company_id = :companyId AND p.trip_id = :tripId
                 ORDER BY p.created_at DESC, p.id DESC
                 LIMIT 1
                """)
                .param("companyId", companyId).param("tripId", tripId)
                .query(StopSequenceProposalStore::row)
                .optional();
    }

    /** The trip's proposals, newest first. */
    public List<ProposalRow> list(UUID companyId, UUID tripId, int limit) {
        return jdbc.sql(COLUMNS + """
                 WHERE p.company_id = :companyId AND p.trip_id = :tripId
                 ORDER BY p.created_at DESC, p.id DESC
                 LIMIT :limit
                """)
                .param("companyId", companyId).param("tripId", tripId).param("limit", limit)
                .query(StopSequenceProposalStore::row)
                .list();
    }

    /** {@code {a,b,c}} - a PostgreSQL array literal of UUIDs, cast in the statement. */
    static String arrayLiteral(List<UUID> ids) {
        return ids.stream().map(UUID::toString).collect(Collectors.joining(",", "{", "}"));
    }

    private static ProposalRow row(ResultSet rs, int rowNum) throws SQLException {
        return new ProposalRow(rs.getObject("id", UUID.class), rs.getObject("trip_id", UUID.class),
                rs.getLong("trip_version"), uuids(rs.getArray("stop_ids")), Status.valueOf(rs.getString("status")),
                rs.getObject("proposed_by", UUID.class), rs.getString("proposed_by_name"),
                rs.getBigDecimal("distance_km_before"), rs.getBigDecimal("distance_km_after"),
                (Integer) rs.getObject("window_violations_before"), (Integer) rs.getObject("window_violations_after"),
                rs.getObject("decided_by", UUID.class), rs.getString("decided_by_name"),
                rs.getObject("decided_at", OffsetDateTime.class), rs.getString("decision_reason"),
                rs.getObject("created_at", OffsetDateTime.class));
    }

    private static List<UUID> uuids(Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        Object[] values = (Object[]) array.getArray();
        List<UUID> ids = new ArrayList<>(values.length);
        for (Object value : values) {
            ids.add(value instanceof UUID uuid ? uuid : UUID.fromString(value.toString()));
        }
        return List.copyOf(ids);
    }
}
