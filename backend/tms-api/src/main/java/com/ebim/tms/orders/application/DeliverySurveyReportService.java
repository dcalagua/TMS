package com.ebim.tms.orders.application;

import com.ebim.tms.orders.domain.DeliverySurvey;
import com.ebim.tms.orders.domain.TransportOrder;
import com.ebim.tms.orders.infrastructure.DeliverySurveyRepository;
import com.ebim.tms.orders.infrastructure.TransportOrderRepository;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the delivery surveys back for the office (V80): the satisfaction tile on the reports page.
 * Company-scoped in every query; RLS filters the same rows again (ADR-005).
 */
@Service
public class DeliverySurveyReportService {

    static final int RECENT = 10;
    static final int MAX_DAYS = 366;

    private final DeliverySurveyRepository surveys;
    private final TransportOrderRepository orders;

    public DeliverySurveyReportService(DeliverySurveyRepository surveys, TransportOrderRepository orders) {
        this.surveys = surveys;
        this.orders = orders;
    }

    /**
     * @param from first day, inclusive, in the company's zone; defaults to 30 days ago
     * @param to last day, inclusive; defaults to today
     */
    @Transactional(readOnly = true)
    public DeliverySurveySummaryView summary(CompanyScope scope, LocalDate from, LocalDate to) {
        LocalDate last = to == null ? scope.today() : to;
        LocalDate first = from == null ? last.minusDays(29) : from;
        if (first.isAfter(last)) {
            throw new InvalidRequestException("'from' must not be after 'to'.");
        }
        if (first.plusDays(MAX_DAYS).isBefore(last)) {
            throw new InvalidRequestException("The period may span at most " + MAX_DAYS + " days.");
        }
        OffsetDateTime start = first.atStartOfDay(scope.zoneId()).toOffsetDateTime();
        OffsetDateTime end = last.plusDays(1).atStartOfDay(scope.zoneId()).toOffsetDateTime();
        UUID companyId = scope.companyId();

        Map<Integer, Long> counts = new HashMap<>();
        for (Object[] row : surveys.countByRating(companyId, start, end)) {
            counts.put(((Number) row[0]).intValue(), ((Number) row[1]).longValue());
        }

        List<DeliverySurvey> latest = surveys.findRecent(companyId, start, end, PageRequest.of(0, RECENT));
        Set<UUID> orderIds = latest.stream().map(DeliverySurvey::orderId).collect(Collectors.toSet());
        Map<UUID, String> numbers = orderIds.isEmpty() ? Map.of()
                : orders.findAllById(orderIds).stream()
                        .filter(order -> companyId.equals(order.companyId()))
                        .collect(Collectors.toMap(TransportOrder::id, TransportOrder::orderNumber,
                                (a, b) -> a));
        List<DeliverySurveySummaryView.Recent> recent = latest.stream()
                .map(survey -> new DeliverySurveySummaryView.Recent(survey.orderId(), numbers.get(survey.orderId()),
                        survey.rating(), survey.comment(), survey.createdAt()))
                .toList();
        return DeliverySurveySummaryView.of(counts, recent);
    }
}
