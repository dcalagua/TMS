package com.ebim.tms.planning.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Several engines' proposals for the same run, measured with one ruler (ADR-034,
 * {@link ProposalMeter}). Writes nothing.
 *
 * <p>Each engine is run on the identical snapshot - same eligible orders, same free fleet, same
 * travel matrix - and every proposal is driven the same way, so a difference between two rows is a
 * difference between the plans. {@code HEURISTIC_V1}, which scores nothing itself, gets figures
 * here for the first time.
 *
 * @param baselineEngine the row the others are compared against ({@code HEURISTIC_V1} when present)
 * @param engines        one row per engine, in the order asked
 */
@DeclaredNullability
public record AutoPlanComparisonView(@Nullable String baselineEngine, List<Row> engines) {

    public AutoPlanComparisonView {
        engines = List.copyOf(engines);
    }

    /**
     * One engine's proposal, measured.
     *
     * @param distanceSavingPercent kilometres saved against the baseline, in percent; null for the
     *                              baseline itself or when the baseline drives nothing
     */
    @DeclaredNullability
    public record Row(String engine, int trips, int vehicles, int plannedOrders, int unplannedOrders,
            int lateOrders, BigDecimal totalDistanceKm, long totalDurationMinutes,
            @Nullable BigDecimal weightUtilizationPercent, @Nullable BigDecimal volumeUtilizationPercent,
            boolean distanceEstimated, @Nullable BigDecimal distanceSavingPercent) {
    }
}
