package com.ebim.tms.orders.application.port;

import com.ebim.tms.orders.domain.DeliverySurvey;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Where delivery surveys are kept ({@code tms.delivery_survey}). Implemented in {@code infrastructure}
 * over the JPA repository; the method names are the repository's on purpose, so the query each one runs is
 * obvious from the call site.
 */
public interface DeliverySurveyStorePort {

    Optional<DeliverySurvey> findByCompanyIdAndOrderId(UUID companyId, UUID orderId);

    /**
     * The one write of the anonymous survey route, as one statement: two phones submitting at once for
     * the same order produce one row and no constraint error (the loser reads the winner's row).
     */
    int insertIfAbsent(UUID companyId, UUID orderId, UUID linkId, int rating, String comment,
            OffsetDateTime createdAt);

    /** Rating counts in a period, for the satisfaction tile: rating -> how many. */
    Map<Integer, Long> countByRating(UUID companyId, OffsetDateTime from, OffsetDateTime to);

    /** The latest {@code limit} ratings of the period, newest first. */
    List<DeliverySurvey> findRecent(UUID companyId, OffsetDateTime from, OffsetDateTime to, int limit);
}
