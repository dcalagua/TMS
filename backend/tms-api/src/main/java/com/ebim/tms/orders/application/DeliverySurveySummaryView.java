package com.ebim.tms.orders.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The satisfaction tile (V80): the ratings customers gave through their tracking links in a period.
 *
 * <p>NPS-like on a five-point scale: 5 is a promoter, 4 is passive, 1 to 3 are detractors, and the
 * score is the percentage of promoters minus the percentage of detractors (-100..100). It is labelled
 * "like" NPS on purpose: the question asked is "how was the delivery", not "would you recommend us".
 *
 * @param distribution count per rating, keys "1".."5", always all five
 * @param averageRating one decimal, null with no rating
 * @param score null with no rating
 */
@DeclaredNullability
public record DeliverySurveySummaryView(
        long count,
        @Nullable BigDecimal averageRating,
        Map<String, Long> distribution,
        long promoters,
        long passives,
        long detractors,
        @Nullable Integer score,
        List<Recent> recent) {

    @DeclaredNullability
    public record Recent(UUID orderId, String orderNumber, int rating, @Nullable String comment,
            OffsetDateTime createdAt) {
    }

    /** Builds the figures from a count per rating; ratings outside 1..5 cannot exist (a CHECK) and are ignored. */
    public static DeliverySurveySummaryView of(Map<Integer, Long> countsByRating, List<Recent> recent) {
        Map<String, Long> distribution = new LinkedHashMap<>();
        long count = 0;
        long weighted = 0;
        for (int rating = 1; rating <= 5; rating++) {
            long n = countsByRating.getOrDefault(rating, 0L);
            distribution.put(Integer.toString(rating), n);
            count += n;
            weighted += n * rating;
        }
        long promoters = distribution.get("5");
        long passives = distribution.get("4");
        long detractors = distribution.get("1") + distribution.get("2") + distribution.get("3");
        BigDecimal average = count == 0 ? null
                : BigDecimal.valueOf(weighted).divide(BigDecimal.valueOf(count), 1, RoundingMode.HALF_UP);
        Integer score = count == 0 ? null
                : (int) Math.round((promoters - detractors) * 100.0 / count);
        return new DeliverySurveySummaryView(count, average, distribution, promoters, passives, detractors, score,
                List.copyOf(recent));
    }
}
