import { render, screen, within } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import type { FleetScenarioResult, FleetSimulationView } from "../../shared/api/fleetSimulationApi";
import { FleetSimulationResults } from "./FleetSimulatorPage";
import { MAX_SCENARIOS, buildScenarios, defaultForm, headline, scenarioCount, scenarioLabel } from "./fleetSimulation";

/**
 * El simulador de flota (ADR-040): qué escenarios se piden, cómo se nombran, la frase que resume
 * la simulación y la tabla con el recomendado marcado.
 */

function scenario(over: Partial<FleetScenarioResult>): FleetScenarioResult {
  return {
    id: "S0", kind: "CURRENT_FLEET", status: "SOLVED", invalidReason: null, requestedVehicles: null,
    vehicleTypeId: null, vehicleTypeCode: null, mix: [], windowMinutes: null, depotId: null, depotCode: null,
    vehiclesAtDepot: null, fleetSize: 10, virtualVehicles: 0, vehiclesUsed: 10, trips: 10, plannedOrders: 200,
    unplannedOrders: 0, lateOrders: 0, totalDistanceKm: 900, totalDurationMinutes: 4800,
    weightUtilizationPercent: 70, volumeUtilizationPercent: 40, estimatedCost: 9000, currency: "PEN",
    costUnavailable: null, mixesPriceAndCost: false, costIncompleteTrips: 0, co2Kg: 450, co2CoveredTrips: 10, costDeltaVsBaseline: 0,
    distanceDeltaKmVsBaseline: 0, vehiclesUsedDeltaVsBaseline: 0, recommended: false, solveMillis: 900,
    ...over,
  };
}

const VIEW: FleetSimulationView = {
  runId: "r", planningDate: "2026-12-01", orders: 200, excludedByCalendar: 0, availableVehicles: 10,
  distanceEstimated: true, baselineId: "S0", recommendedId: "S2", recommendation: "ALL_ON_TIME_FEWEST_VEHICLES",
  elapsedMillis: 21000, scenarioTimeLimitSeconds: 7, budgetExhausted: false,
  scenarios: [
    scenario({ id: "S0" }),
    scenario({ id: "S1", kind: "FLEET_SIZE", requestedVehicles: 8, fleetSize: 8, vehiclesUsed: 8, lateOrders: 4,
      estimatedCost: 7400, costDeltaVsBaseline: -1600 }),
    scenario({ id: "S2", kind: "FLEET_SIZE", requestedVehicles: 9, fleetSize: 9, vehiclesUsed: 9, recommended: true,
      estimatedCost: 7760, costDeltaVsBaseline: -1240 }),
    scenario({ id: "S3", kind: "FLEET_SIZE", requestedVehicles: 12, fleetSize: 12, virtualVehicles: 2, vehiclesUsed: 9,
      estimatedCost: 7760, costDeltaVsBaseline: -1240 }),
    scenario({ id: "S4", kind: "SECOND_DEPOT", status: "INVALID", invalidReason: "DEPOT_WITHOUT_COORDINATES",
      depotCode: "CD-CALLAO" }),
  ],
};

describe("los escenarios que se piden", () => {
  it("barre la flota, suma ventanas y segundo depósito, y nunca pasa del tope", () => {
    const form = { ...defaultForm(10), sweepFrom: 7, sweepTo: 10, widen: true, secondDepot: true, depotId: "d" };
    expect(buildScenarios(form)).toEqual([
      { kind: "FLEET_SIZE", vehicles: 7, vehicleTypeId: undefined },
      { kind: "FLEET_SIZE", vehicles: 8, vehicleTypeId: undefined },
      { kind: "FLEET_SIZE", vehicles: 9, vehicleTypeId: undefined },
      { kind: "FLEET_SIZE", vehicles: 10, vehicleTypeId: undefined },
      { kind: "WIDER_WINDOWS", windowMinutes: 30 },
      { kind: "SECOND_DEPOT", depotId: "d", vehiclesAtDepot: 5 },
    ]);
    const wide = { ...form, sweepFrom: 1, sweepTo: 40 };
    expect(scenarioCount(wide)).toBe(MAX_SCENARIOS);
    // Un segundo depósito sin elegir no se pide.
    expect(buildScenarios({ ...defaultForm(4), sweep: false, secondDepot: true })).toEqual([]);
  });
});

describe("la frase", () => {
  it("dice con cuántos camiones se atiende todo a tiempo, qué pasa con uno menos y cuánto se ahorra", () => {
    // El importe va con el formato del locale; el resto de la frase es fijo.
    const sentence = headline(VIEW) ?? "";
    expect(sentence).toMatch(/^Con 9 camiones atiendes todo a tiempo; con 8, 4 paradas tarde; ahorro .*1.?240.*\/día vs hoy$/);
  });

  it("no recomienda algo que no cumple: lo dice", () => {
    const late: FleetSimulationView = {
      ...VIEW, recommendation: "FEWEST_LATE_OR_UNPLANNED", recommendedId: "S1",
      scenarios: [scenario({ id: "S0", lateOrders: 6 }), scenario({ id: "S1", kind: "FLEET_SIZE", requestedVehicles: 8,
        lateOrders: 2, unplannedOrders: 1, recommended: true, costDeltaVsBaseline: null })],
    };
    expect(headline(late)).toBe("Ningún escenario atiende todo a tiempo; el mejor es «8 camiones» con 2 paradas tarde y 1 sin asignar");
  });

  it("nombra cada escenario", () => {
    expect(scenarioLabel(VIEW.scenarios[0])).toBe("Flota actual (10)");
    expect(scenarioLabel(scenario({ kind: "WIDER_WINDOWS", windowMinutes: 30 }))).toBe("Ventanas +30 min");
    expect(scenarioLabel(scenario({ kind: "SECOND_DEPOT", depotCode: "CD-CALLAO" }))).toBe("2.º depósito CD-CALLAO");
  });
});

describe("la tabla de escenarios", () => {
  it("marca el recomendado, la línea base, los camiones simulados y el escenario inválido", () => {
    render(<FleetSimulationResults view={VIEW} sentence={headline(VIEW)} best={VIEW.scenarios[2]} />);

    expect(screen.getByText(/^Con 9 camiones atiendes todo a tiempo/)).toBeInTheDocument();
    const table = screen.getByRole("table", { name: "Comparación de escenarios" });
    const recommended = within(table).getByText("9 camiones").closest("tr") as HTMLElement;
    expect(within(recommended).getByText("Recomendado")).toBeInTheDocument();
    expect(within(within(table).getByText("Flota actual (10)").closest("tr") as HTMLElement).getByText("Hoy"))
      .toBeInTheDocument();
    expect(within(within(table).getByText("12 camiones").closest("tr") as HTMLElement).getByText("+2 simulados"))
      .toBeInTheDocument();
    expect(within(table).getAllByText("El depósito no tiene coordenadas").length).toBeGreaterThan(0);
  });

  it("marca el escenario cuyo costo deja fuera algún cargo, y lo explica arriba", () => {
    const { rerender } = render(<FleetSimulationResults view={VIEW} sentence={headline(VIEW)} best={VIEW.scenarios[2]} />);
    expect(screen.queryByText("Costo incompleto")).not.toBeInTheDocument();
    expect(screen.queryByText(/puede quedarse corto/)).not.toBeInTheDocument();

    const scenarios = VIEW.scenarios.map((s) => (s.id === "S1" ? { ...s, costIncompleteTrips: 3 } : s));
    rerender(<FleetSimulationResults view={{ ...VIEW, scenarios }} sentence={headline(VIEW)} best={scenarios[2]} />);
    expect(screen.getByText(/puede quedarse corto/)).toBeInTheDocument();
    const row = screen.getByText("8 camiones").closest("tr") as HTMLElement;
    expect(within(row).getByText("Costo incompleto")).toBeInTheDocument();
    expect(screen.getAllByText("Costo incompleto")).toHaveLength(1);
  });
});
