import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { SequenceOptimizationView, SequencePlan } from "../../../shared/api/routeOptimizationApi";
import { RouteOptimizationDrawer } from "./RouteOptimizationDrawer";

/**
 * «Optimizar secuencia» (ADR-031). Lo que se protege: el antes y el después con sus cifras, que la
 * procedencia de las distancias se dice, que aplicar pasa por `confirmDialog` y manda el orden
 * propuesto con la versión del viaje, y que sin mejora no hay botón que aplicar.
 */

const confirmDialog = vi.fn(async () => true);
vi.mock("../../../lib/ui", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../../lib/ui")>()),
  confirmDialog: (...args: unknown[]) => confirmDialog(...(args as [])),
  notifySuccess: vi.fn(),
  notifyError: vi.fn(),
}));

function plan(ids: string[], km: number, minutes: number, violations: number): SequencePlan {
  return {
    destinationIds: ids, distanceKm: km, drivingMinutes: minutes, totalMinutes: minutes + 40,
    windowViolations: violations, unscheduledStops: 0,
    stops: ids.map((id, index) => ({
      sequence: index + 1, destinationId: id, code: id.toUpperCase(), name: `Cliente ${id.toUpperCase()}`,
      latitude: -12.05 - index * 0.04, longitude: -77.03, windowStart: null, windowEnd: null,
      legKm: 5, legMinutes: 10, etaArrivalAt: "2026-12-01T11:30:00Z", etaDepartureAt: "2026-12-01T11:40:00Z",
      waitMinutes: 0, missesWindow: false,
    })),
  };
}

const IMPROVED: SequenceOptimizationView = {
  tripId: "trip-1", shipmentNumber: "SH-00000042", tripVersion: 7, tripStatus: "DRAFT", applicable: true,
  notApplicableReason: null, algorithm: "JSPRIT_VRPTW", provenance: "ESTIMATE", provider: "LOCAL_GEODESIC",
  departureAt: "2026-12-01T11:00:00Z", departureAssumed: true,
  origin: { id: "o", code: "CD", name: "CD Lima", latitude: -12.04, longitude: -77.04 },
  current: plan(["d4", "d1", "d3", "d2"], 58.9, 140, 1),
  proposed: plan(["d1", "d2", "d3", "d4"], 23.5, 56, 0),
  savingsKm: 35.4, savingsPercent: 60.1, savingsMinutes: 84, improved: true, unlocatedStops: 0, lastChange: null,
};

let proposal: SequenceOptimizationView = IMPROVED;
const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
  const url = String(input);
  if (url.endsWith("/sequence-optimization/apply")) {
    return new Response(JSON.stringify({ trip: { id: "trip-1" }, stops: [] }), {
      status: 200, headers: { "content-type": "application/json" },
    });
  }
  void init;
  return new Response(JSON.stringify(proposal), { status: 200, headers: { "content-type": "application/json" } });
});

beforeEach(() => {
  proposal = IMPROVED;
  confirmDialog.mockClear();
  fetchMock.mockClear();
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
});

function renderDrawer(canApply = true) {
  const onApplied = vi.fn();
  const onClose = vi.fn();
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  render(
    <QueryClientProvider client={queryClient}>
      <RouteOptimizationDrawer companyId="company-1" tripId="trip-1" canApply={canApply}
        onClose={onClose} onApplied={onApplied} />
    </QueryClientProvider>,
  );
  return { onApplied, onClose };
}

describe("el drawer de optimizar secuencia", () => {
  it("muestra km antes y después, el ahorro y que las distancias son estimadas", async () => {
    renderDrawer();

    expect(await screen.findByText("23,5 km")).toBeInTheDocument();
    expect(screen.getByText("antes 58,9 km")).toBeInTheDocument();
    expect(screen.getByText("60,1 %")).toBeInTheDocument();
    expect(screen.getByText("Distancias estimadas")).toBeInTheDocument();
    // Ventanas incumplidas: 0 ahora, 1 antes.
    expect(screen.getByText("antes 1")).toBeInTheDocument();
    expect(screen.getByRole("application", { name: "Mapa de recorrido actual y propuesto" })).toBeInTheDocument();
  });

  it("aplica tras confirmar, con el orden propuesto y la versión del viaje", async () => {
    const { onApplied } = renderDrawer();
    const apply = await screen.findByRole("button", { name: "Aplicar" });

    await userEvent.click(apply);

    expect(confirmDialog).toHaveBeenCalledTimes(1);
    await waitFor(() => expect(onApplied).toHaveBeenCalled());
    const applyCall = fetchMock.mock.calls.find(([url]) => String(url).endsWith("/apply"));
    expect(applyCall).toBeDefined();
    expect(JSON.parse(String(applyCall?.[1]?.body))).toEqual({
      destinationIds: ["d1", "d2", "d3", "d4"], version: 7, source: "OPTIMIZED",
    });
  });

  it("sin mejora lo dice y no deja aplicar", async () => {
    proposal = { ...IMPROVED, improved: false, proposed: IMPROVED.current, savingsKm: 0, savingsPercent: 0, savingsMinutes: 0 };
    renderDrawer();

    expect(await screen.findByText("La secuencia actual ya es la mejor que encontró el optimizador.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Aplicar" })).toBeDisabled();
  });

  it("sin permiso de gestión se ve la propuesta pero no se aplica", async () => {
    renderDrawer(false);

    expect(await screen.findByText("23,5 km")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Aplicar" })).toBeDisabled();
  });
});
