package com.ebim.tms.orders.infrastructure;

import com.ebim.tms.orders.application.port.DeliverySurveyStorePort;
import com.ebim.tms.orders.domain.DeliverySurvey;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/** {@link DeliverySurveyStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class DeliverySurveyStoreAdapter implements DeliverySurveyStorePort {

    private final DeliverySurveyRepository surveys;

    public DeliverySurveyStoreAdapter(DeliverySurveyRepository surveys) {
        this.surveys = surveys;
    }

    @Override
    public Optional<DeliverySurvey> findByCompanyIdAndOrderId(UUID companyId, UUID orderId) {
        return surveys.findByCompanyIdAndOrderId(companyId, orderId);
    }

    @Override
    public int insertIfAbsent(UUID companyId, UUID orderId, UUID linkId, int rating, String comment,
            OffsetDateTime createdAt) {
        return surveys.insertIfAbsent(companyId, orderId, linkId, rating, comment, createdAt);
    }

    @Override
    public Map<Integer, Long> countByRating(UUID companyId, OffsetDateTime from, OffsetDateTime to) {
        Map<Integer, Long> counts = new HashMap<>();
        for (Object[] row : surveys.countByRating(companyId, from, to)) {
            counts.put(((Number) row[0]).intValue(), ((Number) row[1]).longValue());
        }
        return counts;
    }

    @Override
    public List<DeliverySurvey> findRecent(UUID companyId, OffsetDateTime from, OffsetDateTime to, int limit) {
        return surveys.findRecent(companyId, from, to, PageRequest.of(0, limit));
    }
}
