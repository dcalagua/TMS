package com.ebim.tms.planning.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A fleet simulation's answer (ADR-040): every scenario planned by {@code OPTIMIZED_VRP_V1} on the
 * same day and measured with one ruler ({@link ProposalMeter}), priced with the same rules as an
 * auto-plan preview, and the recommended one marked. Writes nothing.
 *
 * @param orders             orders the scenarios plan (eligible and serviceable on the date)
 * @param excludedByCalendar eligible orders the calendar keeps off this date in every scenario
 * @param availableVehicles  today's free fleet - the baseline's size
 * @param distanceEstimated  whether any distance is a local estimate rather than a road figure
 * @param baselineId         the {@link Kind#CURRENT_FLEET} scenario's id
 * @param recommendedId      the recommended scenario's id, or null when none could be solved
 * @param recommendation     why it was recommended
 * @param scenarioTimeLimitSeconds the search ceiling each scenario was given
 * @param budgetExhausted    true when a scenario was still running at the budget and was not waited for
 */
@DeclaredNullability
public record FleetSimulationView(
        UUID runId,
        LocalDate planningDate,
        int orders,
        int excludedByCalendar,
        int availableVehicles,
        boolean distanceEstimated,
        String baselineId,
        @Nullable String recommendedId,
        Recommendation recommendation,
        long elapsedMillis,
        long scenarioTimeLimitSeconds,
        boolean budgetExhausted,
        List<ScenarioResult> scenarios) {

    public FleetSimulationView {
        scenarios = List.copyOf(scenarios);
    }

    /** Re-exported so the view's JSON names the same values the request takes. */
    public enum Kind {
        CURRENT_FLEET, FLEET_SIZE, VEHICLE_MIX, WIDER_WINDOWS, SECOND_DEPOT;

        static Kind of(FleetSimulationRequest.Kind kind) {
            return valueOf(kind.name());
        }
    }

    public enum Status {
        /** Planned and measured. */
        SOLVED,
        /** Still searching when the simulation's budget ran out; nothing is reported for it. */
        TIMED_OUT,
        /** Could not be built - an unknown vehicle type, a depot without coordinates, ... */
        INVALID
    }

    /** Why a scenario could not be built, or failed. */
    public enum InvalidReason {
        NO_FLEET,
        NO_FREE_FLEET,
        EMPTY_FLEET,
        FLEET_TOO_LARGE,
        VEHICLES_REQUIRED,
        UNKNOWN_VEHICLE_TYPE,
        MIX_REQUIRED,
        WINDOW_MINUTES_REQUIRED,
        DEPOT_REQUIRED,
        DEPOT_NOT_FOUND,
        DEPOT_WITHOUT_COORDINATES,
        DEPOT_IS_THE_RUN_ORIGIN,
        FLEET_TOO_SMALL_TO_SPLIT,
        /** The optimiser itself failed on it. */
        SOLVER_FAILED
    }

    public enum Recommendation {
        /** Every order planned and on time; of those scenarios, the fewest trucks, then the cheapest. */
        ALL_ON_TIME_FEWEST_VEHICLES,
        /** No scenario plans everything on time; the one that leaves the fewest orders late or out. */
        FEWEST_LATE_OR_UNPLANNED,
        /** Nothing could be solved. */
        NONE
    }

    /** Why a scenario has no cost, or null when it has one. Mirrors {@code ProposalPricing.UnpricedReason}. */
    public enum CostUnavailable {
        NO_TRIPS, NO_AGREEMENT_FOR_SOME_TRIP, MIXED_CURRENCIES, OWN_FLEET_NOT_COSTABLE, NOT_SOLVED
    }

    /**
     * One scenario, measured.
     *
     * @param id                stable within the response ({@code S0} is the baseline)
     * @param fleetSize         trucks the scenario made available
     * @param virtualVehicles   of which this many do not exist - copies of a real truck, costed as it
     * @param vehiclesUsed      trucks the plan actually uses
     * @param totalDurationMinutes driving plus service, open routes
     * @param estimatedCost     the plan's cost in one currency, or null with {@code costUnavailable}
     * @param costIncompleteTrips trips whose price leaves out a charge for want of a datum, so the cost may fall
     *                          short ({@link ProposalPricing#incompleteTrips}); zero without a cost
     * @param co2Kg             kg CO2e from the V73 emission factors, or null when any truck used has
     *                          no factor (never a partial sum, never zero)
     * @param co2CoveredTrips   trips with a factor - how far {@code co2Kg} could be computed
     * @param costDeltaVsBaseline cost minus the baseline's, in the same currency; null when either is unknown
     * @param solveMillis       how long the search took
     */
    @DeclaredNullability
    public record ScenarioResult(
            String id,
            Kind kind,
            Status status,
            @Nullable InvalidReason invalidReason,
            @Nullable Integer requestedVehicles,
            @Nullable UUID vehicleTypeId,
            @Nullable String vehicleTypeCode,
            List<MixView> mix,
            @Nullable Integer windowMinutes,
            @Nullable UUID depotId,
            @Nullable String depotCode,
            @Nullable Integer vehiclesAtDepot,
            int fleetSize,
            int virtualVehicles,
            int vehiclesUsed,
            int trips,
            int plannedOrders,
            int unplannedOrders,
            int lateOrders,
            @Nullable BigDecimal totalDistanceKm,
            long totalDurationMinutes,
            @Nullable BigDecimal weightUtilizationPercent,
            @Nullable BigDecimal volumeUtilizationPercent,
            @Nullable BigDecimal estimatedCost,
            @Nullable String currency,
            @Nullable CostUnavailable costUnavailable,
            boolean mixesPriceAndCost,
            int costIncompleteTrips,
            @Nullable BigDecimal co2Kg,
            int co2CoveredTrips,
            @Nullable BigDecimal costDeltaVsBaseline,
            @Nullable BigDecimal distanceDeltaKmVsBaseline,
            int vehiclesUsedDeltaVsBaseline,
            boolean recommended,
            long solveMillis) {

        public ScenarioResult {
            mix = mix == null ? List.of() : List.copyOf(mix);
        }

        /** Every order planned, none late. */
        public boolean allOnTime() {
            return status == Status.SOLVED && unplannedOrders == 0 && lateOrders == 0;
        }
    }

    /** One line of a vehicle mix, with the type's code for display. */
    @DeclaredNullability
    public record MixView(UUID vehicleTypeId, @Nullable String vehicleTypeCode, int count) {
    }
}
