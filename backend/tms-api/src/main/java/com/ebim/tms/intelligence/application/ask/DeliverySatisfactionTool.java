package com.ebim.tms.intelligence.application.ask;

import com.ebim.tms.intelligence.application.AiToolDefinition;
import com.ebim.tms.orders.application.DeliverySurveyReportService;
import com.ebim.tms.orders.application.DeliverySurveySummaryView;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * "¿Cuál es la satisfacción promedio de los clientes?" - the delivery survey summary
 * ({@link DeliverySurveyReportService}, V80): count, average, distribution and the NPS-like score.
 * The recent low ratings are given by order number and rating only: customers' free-text comments
 * are not sent to the model (ADR-035 section 5) - the reports screen shows them.
 */
@Component
public class DeliverySatisfactionTool implements AskTool {

    private final DeliverySurveyReportService surveyService;

    public DeliverySatisfactionTool(DeliverySurveyReportService surveyService) {
        this.surveyService = surveyService;
    }

    @Override
    public AiToolDefinition definition() {
        return new AiToolDefinition("delivery_satisfaction",
                "Customer satisfaction from the post-delivery survey (1-5 stars) over a date range: number of answers, "
                        + "average rating, distribution, promoters/passives/detractors and an NPS-like score (-100..100), "
                        + "plus the order numbers of recent low ratings. Call this for questions about customer "
                        + "satisfaction, ratings, survey or complaints about deliveries.",
                AskArgs.object(AskArgs.rangeProperties("the last 30 days"), List.of()));
    }

    @Override
    public Permission permission() {
        return Permission.ORDERS_ORDER_READ;
    }

    @Override
    public AskToolOutput execute(CompanyScope scope, Map<String, Object> input) {
        AskArgs.Range range = new AskArgs(input).range(scope, 30);
        DeliverySurveySummaryView summary = surveyService.summary(scope, range.from(), range.to());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("from", range.from().toString());
        data.put("to", range.to().toString());
        data.put("answers", summary.count());
        data.put("averageRating", summary.averageRating());
        data.put("distribution", summary.distribution());
        data.put("promoters", summary.promoters());
        data.put("passives", summary.passives());
        data.put("detractors", summary.detractors());
        data.put("npsLikeScore", summary.score());
        data.put("recentLowRatings", summary.recent().stream()
                .filter(recent -> recent.rating() <= 3)
                .map(recent -> Map.of("order", recent.orderNumber() == null ? "?" : recent.orderNumber(),
                        "rating", recent.rating(),
                        "date", recent.createdAt() == null ? "" : recent.createdAt().toLocalDate().toString()))
                .toList());
        return new AskToolOutput(data, 1, List.of(new AskView.Link("Satisfacción de clientes",
                "/reporting?from=" + range.from() + "&to=" + range.to())));
    }
}
