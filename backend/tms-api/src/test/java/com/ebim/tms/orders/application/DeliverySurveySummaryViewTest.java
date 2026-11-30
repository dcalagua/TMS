package com.ebim.tms.orders.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DeliverySurveySummaryViewTest {

    @Test
    @DisplayName("average, distribution and the NPS-like score: 5 promotes, 4 is passive, 1-3 detract")
    void figures() {
        DeliverySurveySummaryView view = DeliverySurveySummaryView.of(Map.of(5, 6L, 4, 2L, 2, 1L, 1, 1L), List.of());
        assertThat(view.count()).isEqualTo(10);
        assertThat(view.averageRating()).isEqualByComparingTo(new BigDecimal("4.1"));
        assertThat(view.distribution()).containsExactly(Map.entry("1", 1L), Map.entry("2", 1L), Map.entry("3", 0L),
                Map.entry("4", 2L), Map.entry("5", 6L));
        assertThat(view.promoters()).isEqualTo(6);
        assertThat(view.passives()).isEqualTo(2);
        assertThat(view.detractors()).isEqualTo(2);
        assertThat(view.score()).isEqualTo(40);
    }

    @Test
    @DisplayName("no rating: zero count, no average, no score - never a misleading 0")
    void empty() {
        DeliverySurveySummaryView view = DeliverySurveySummaryView.of(Map.of(), List.of());
        assertThat(view.count()).isZero();
        assertThat(view.averageRating()).isNull();
        assertThat(view.score()).isNull();
        assertThat(view.distribution()).hasSize(5);
    }
}
