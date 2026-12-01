package com.ebim.tms.planning.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * What to simulate on a planning run's day (ADR-040). Each scenario changes one thing against the
 * run's day as it is; the current free fleet ({@link Kind#CURRENT_FLEET}) is always simulated too,
 * first, as the baseline every saving is measured against.
 *
 * @param scenarios one to twelve scenarios; the server's own cap
 *                  ({@code tms.planning.fleet-simulation.max-scenarios}) applies on top
 */
public record FleetSimulationRequest(@NotEmpty @Size(max = 12) List<@Valid @NotNull Scenario> scenarios) {

    public FleetSimulationRequest {
        scenarios = scenarios == null ? List.of() : List.copyOf(scenarios);
    }

    /** What a scenario changes. */
    public enum Kind {
        /** Today's free fleet, as it is. The baseline. */
        CURRENT_FLEET,
        /** Exactly {@code vehicles} trucks: the free fleet first, then copies of one of its trucks. */
        FLEET_SIZE,
        /** A fleet of so many of each vehicle type. */
        VEHICLE_MIX,
        /** Every requested window opened by {@code windowMinutes} on both sides. */
        WIDER_WINDOWS,
        /** {@code vehiclesAtDepot} of today's trucks leave from a second warehouse. */
        SECOND_DEPOT
    }

    /**
     * One scenario.
     *
     * @param kind            what it changes
     * @param vehicles        {@link Kind#FLEET_SIZE}: the fleet size
     * @param vehicleTypeId   {@link Kind#FLEET_SIZE}: optionally, the type the fleet is made of
     * @param mix             {@link Kind#VEHICLE_MIX}: how many of each type
     * @param windowMinutes   {@link Kind#WIDER_WINDOWS}: minutes added before and after each window
     * @param depotId         {@link Kind#SECOND_DEPOT}: the second warehouse, an origin of the company
     * @param vehiclesAtDepot {@link Kind#SECOND_DEPOT}: how many trucks leave from it; default half
     */
    public record Scenario(
            @NotNull Kind kind,
            @Min(1) @Max(500) Integer vehicles,
            UUID vehicleTypeId,
            @Size(max = 10) List<@Valid @NotNull MixEntry> mix,
            @Min(5) @Max(480) Integer windowMinutes,
            UUID depotId,
            @Min(1) @Max(500) Integer vehiclesAtDepot) {

        public Scenario {
            mix = mix == null ? List.of() : List.copyOf(mix);
        }

        public static Scenario currentFleet() {
            return new Scenario(Kind.CURRENT_FLEET, null, null, null, null, null, null);
        }
    }

    /** So many vehicles of one type. */
    public record MixEntry(@NotNull UUID vehicleTypeId, @Min(0) @Max(500) int count) {
    }
}
