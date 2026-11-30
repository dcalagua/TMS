import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { AutoPlanComparisonView, EngineComparisonRow } from "../../shared/api/routeOptimizationApi";
import { EngineComparisonTable } from "./EngineComparisonTable";
import { bestByKm } from "../trips/routeOptimization/sequenceUtils";

/**
 * La comparación de motores del auto-plan (ADR-031): el ahorro frente a HEURISTIC_V1 se muestra, y
 * «Menos km» no premia a un motor que planifica menos pedidos.
 */

function row(engine: string, km: number, unplanned = 0, saving: number | null = null): EngineComparisonRow {
  return {
    engine, trips: 2, vehicles: 2, plannedOrders: 6 - unplanned, unplannedOrders: unplanned, lateOrders: 0,
    totalDistanceKm: km, totalDurationMinutes: 300, weightUtilizationPercent: 85.7, volumeUtilizationPercent: 7.5,
    distanceEstimated: true, distanceSavingPercent: saving,
  };
}

const VIEW: AutoPlanComparisonView = {
  baselineEngine: "HEURISTIC_V1",
  engines: [row("HEURISTIC_V1", 135.3), row("PLANNING_V2", 70.2, 0, 48.1), row("OPTIMIZED_VRP_V1", 31.6, 0, 76.6)],
};

beforeEach(() => {
  vi.stubGlobal("fetch", vi.fn(async () => new Response(JSON.stringify(VIEW), {
    status: 200, headers: { "content-type": "application/json" },
  })));
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("bestByKm", () => {
  it("elige el de menos km entre los que planifican lo mismo", () => {
    expect(bestByKm(VIEW.engines)).toBe("OPTIMIZED_VRP_V1");
    // Menos km dejando pedidos fuera no gana.
    expect(bestByKm([row("A", 100), row("B", 10, 3)])).toBe("A");
    expect(bestByKm([])).toBeNull();
  });
});

describe("la tabla de comparación de motores", () => {
  it("muestra km y el ahorro frente a la línea base, y marca al ganador", async () => {
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
    render(
      <QueryClientProvider client={queryClient}>
        <EngineComparisonTable companyId="c" runId="r" engines={["HEURISTIC_V1", "PLANNING_V2", "OPTIMIZED_VRP_V1"]}
          selected="OPTIMIZED_VRP_V1" />
      </QueryClientProvider>,
    );

    const table = await screen.findByRole("table", { name: "Comparación de motores" });
    const optimized = within(table).getByText("OPTIMIZED_VRP_V1").closest("tr") as HTMLElement;
    expect(within(optimized).getByText("31,6 km")).toBeInTheDocument();
    expect(within(optimized).getByText("76,6 %")).toBeInTheDocument();
    expect(within(optimized).getByText("Menos km")).toBeInTheDocument();
  });
});
