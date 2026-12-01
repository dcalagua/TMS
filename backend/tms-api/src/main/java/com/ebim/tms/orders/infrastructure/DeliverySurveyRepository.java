package com.ebim.tms.orders.infrastructure;

import com.ebim.tms.orders.domain.DeliverySurvey;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Company-scoped persistence for {@link DeliverySurvey} (V80). Every finder names the company. */
public interface DeliverySurveyRepository extends JpaRepository<DeliverySurvey, UUID> {

    Optional<DeliverySurvey> findByCompanyIdAndOrderId(UUID companyId, UUID orderId);

    /**
     * The one write of the anonymous survey route, as one statement: two phones submitting at once for
     * the same order produce one row and no constraint error (the loser reads the winner's row).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO tms.delivery_survey (company_id, order_id, tracking_link_id, rating, comment, created_at)
            VALUES (:companyId, :orderId, :linkId, :rating, CAST(:comment AS text), :createdAt)
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("companyId") UUID companyId, @Param("orderId") UUID orderId,
            @Param("linkId") UUID linkId, @Param("rating") int rating, @Param("comment") String comment,
            @Param("createdAt") OffsetDateTime createdAt);

    /** Rating counts in a period, for the satisfaction tile: rows of {@code [rating, count]}. */
    @Query("""
            select s.rating, count(s) from DeliverySurvey s
             where s.companyId = :companyId and s.createdAt >= :from and s.createdAt < :to
             group by s.rating
            """)
    List<Object[]> countByRating(@Param("companyId") UUID companyId, @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to);

    /** The latest ratings, newest first. */
    @Query("""
            select s from DeliverySurvey s
             where s.companyId = :companyId and s.createdAt >= :from and s.createdAt < :to
             order by s.createdAt desc
            """)
    List<DeliverySurvey> findRecent(@Param("companyId") UUID companyId, @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to, Pageable pageable);
}
