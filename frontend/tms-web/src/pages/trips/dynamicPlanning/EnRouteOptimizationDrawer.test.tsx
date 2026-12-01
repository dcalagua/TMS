import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { EnRouteOptimizationView } from "../../../shared/api/dynamicPlanningApi";
import type { SequencePlan } from "../../../shared/api/routeOptimizationApi";
import { EnRouteOptimizationDrawer } from "./EnRouteOptimizationDrawer";

/**
 * «Reoptimizar en ruta» (ADR-037). Lo que se protege: que se dice desde dónde se calcula, que las
 * paradas hechas se muestran fijas, que aplicar pasa por `confirmDialog` y manda solo las pendientes
 * en el orden propuesto con la versión del viaje, y que sin mejora no hay nada que aplicar.
 */

const confirmDialog = vi.fn(async () => true);
vi.mock("../../../lib/ui", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../../lib/ui")>()),
  confirmDialog: (...args: unknown[]) => confirmDialog(...(args as [])),
  notifySuccess: vi.fn(),
  notifyError: vi.fn(),
}));

function plan(ids: string[], km: number, violations: number): SequencePlan {
  return {
    destinationIds: ids, distanceKm: km, drivingMinutes: km, totalMinutes: km + 20,
    windowViolations: violations, unscheduledStops: 0,
    stops: ids.map((id, index) => ({
      sequence: index + 2, destinationId: id, code: id.toUpperCase(), name: `Cliente ${id.toUpperCase()}`,
      latitude: -12.1 - index * 0.04, longitude: -77.0, windowStart: null, windowEnd: "12:00:00",
      legKm: 5, legMinutes: 5, etaArrivalAt: "2026-11-30T15:30:00Z", etaDepartureAt: "2026-11-30T15:40:00Z",
      waitMinutes: 0, missesWindow: false,
    })),
  };
}

const IMPROVED: EnRouteOptimizationView = {
  comparison: {
    tripId: "trip-9", shipmentNumber: "SH-00000090", tripVersion: 12, tripStatus: "IN_TRANSIT", applicable: true,
    notApplicableReason: null, algorithm: "JSPRIT_VRPTW", provenance: "ESTIMATE", provider: null,
    departureAt: "2026-11-30T15:00:00Z", departureAssumed: false,
    origin: { id: "", code: "LIVE_POSITION", name: null, latitude: -12.19, longitude: -77.0 },
    current: plan(["near", "middle"], 21.4, 1),
    proposed: plan(["middle", "near"], 15.6, 0),
    savingsKm: 5.8, savingsPercent: 27.1, savingsMinutes: 6, improved: true, unlocatedStops: 0, lastChange: null,
  },
  start: {
    source: "LIVE_POSITION", latitude: -12.19, longitude: -77.0, label: null, at: "2026-11-30T15:00:00Z",
    positionRecordedAt: "2026-11-30T14:59:00Z",
  },
  fixedStops: [{ sequence: 1, destinationId: "far", code: "LEJOS", name: "Cliente Lejos", executionStatus: "COMPLETED" }],
  pendingDestinationIds: ["near", "middle"],
  windowsAtRiskBefore: 1,
  windowsAtRiskAfter: 0,
};

let proposal: EnRouteOptimizationView = IMPROVED;
const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
  const url = String(input);
  if (url.endsWith("/en-route-optimization/apply")) {
    return new Response(JSON.stringify({ trip: { id: "trip-9" }, stops: [] }), {
      status: 200, headers: { "content-type": "application/json" },
    });
  }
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
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  render(
    <QueryClientProvider client={queryClient}>
      <EnRouteOptimizationDrawer companyId="company-1" tripId="trip-9" canApply={canApply}
        onClose={vi.fn()} onApplied={onApplied} />
    </QueryClientProvider>,
  );
  return { onApplied };
}

describe("el drawer de reoptimizar en ruta", () => {
  it("dice desde dónde calcula, muestra las paradas fijas y el ahorro de lo que queda", async () => {
    renderDrawer();

    expect(await screen.findByText(/Última posición del camión/)).toBeInTheDocument();
    expect(screen.getByText(/Cliente Lejos · Atendida/)).toBeInTheDocument();
    expect(screen.getByText("15,6 km")).toBeInTheDocument();
    expect(screen.getByText("antes 21,4 km")).toBeInTheDocument();
    expect(screen.getByText(/deja 0 ventana\(s\) en riesgo \(antes 1\)/)).toBeInTheDocument();
    expect(screen.getByRole("application", { name: "Mapa de recorrido actual y propuesto" })).toBeInTheDocument();
  });

  it("aplica tras confirmar, con las pendientes en el orden propuesto y la versión del viaje", async () => {
    const { onApplied } = renderDrawer();
    await userEvent.click(await screen.findByRole("button", { name: "Aplicar" }));

    expect(confirmDialog).toHaveBeenCalledTimes(1);
    await waitFor(() => expect(onApplied).toHaveBeenCalled());
    const applyCall = fetchMock.mock.calls.find(([url]) => String(url).endsWith("/en-route-optimization/apply"));
    expect(JSON.parse(String((applyCall as unknown as [string, RequestInit])[1].body))).toEqual({
      pendingDestinationIds: ["middle", "near"], version: 12, source: "OPTIMIZED",
    });
  });

  it("sin mejora lo dice y no deja aplicar", async () => {
    proposal = {
      ...IMPROVED,
      comparison: { ...IMPROVED.comparison, improved: false, proposed: IMPROVED.comparison.current, savingsKm: 0, savingsPercent: 0, savingsMinutes: 0 },
    };
    renderDrawer();

    expect(await screen.findByText("El orden que lleva el conductor ya es el mejor que encontró el optimizador.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Aplicar" })).toBeDisabled();
  });

  it("sin permiso de gestión se ve la propuesta pero no se aplica", async () => {
    renderDrawer(false);

    expect(await screen.findByText("15,6 km")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Aplicar" })).toBeDisabled();
  });
});
