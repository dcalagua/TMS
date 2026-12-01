import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { AutoPlanView } from "../../shared/api/planningApi";
import { AutoPlanDrawer } from "./AutoPlanDrawer";

/** El drawer de la planificación automática enseña la propuesta también en un mapa. */

const PREVIEW = {
  applied: false, engine: "OPTIMIZED_VRP_V1", created: [], unplanned: [], ordersConsidered: 3, vehiclesOffered: 2,
  kpis: {
    trips: 2, vehicles: 2, totalDistanceKm: 40, totalDurationMinutes: 200, lateOrders: 0,
    weightUtilizationPercent: null, volumeUtilizationPercent: null, palletUtilizationPercent: null,
    distanceEstimated: false, pricing: { totalCost: null, currency: null, reason: "NO_PROPOSAL", pricedTrips: 0, totalTrips: 2 },
  },
  origin: { locationId: "o", name: "CD Lurín", latitude: -12.27, longitude: -76.87 },
  proposed: [
    {
      vehicleId: "v1", vehicleCode: "VNA-101", routeId: null, orderNumbers: ["P-1", "P-2"], stopCount: 1,
      stops: [{ locationId: "a", name: "Tienda A", latitude: -12.1, longitude: -77.0, orderNumbers: ["P-1", "P-2"] }],
    },
    {
      vehicleId: "v2", vehicleCode: "VNA-102", routeId: null, orderNumbers: ["P-3"], stopCount: 1,
      stops: [{ locationId: "x", name: "Sin GPS", latitude: null, longitude: null, orderNumbers: ["P-3"] }],
    },
  ],
} as unknown as AutoPlanView;

beforeEach(() => {
  vi.stubGlobal("fetch", vi.fn(async (input: RequestInfo | URL) => {
    const url = String(input);
    const body = url.includes("/auto-plan/preview") ? PREVIEW : { baselineEngine: "HEURISTIC_V1", engines: [] };
    return new Response(JSON.stringify(body), { status: 200, headers: { "content-type": "application/json" } });
  }));
});

afterEach(() => {
  vi.unstubAllGlobals();
});

function renderDrawer() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <AutoPlanDrawer companyId="c1" runId="r1" runVersion={1} canApply onClose={() => {}} onApplied={() => {}} />
    </QueryClientProvider>,
  );
}

describe("AutoPlanDrawer", () => {
  it("muestra el mapa de la propuesta y avisa de las paradas sin coordenadas", async () => {
    renderDrawer();
    expect(await screen.findByText("Mapa de la propuesta")).toBeInTheDocument();
    expect(screen.getByText(/1 parada\(s\) sin coordenadas no aparecen en el mapa/)).toBeInTheDocument();
  });

  it("un clic en un viaje lo deja solo en el mapa y otro clic vuelve a todos", async () => {
    renderDrawer();
    const row = (await screen.findByText("VNA-101")).closest("tr")!;
    fireEvent.click(row);
    expect(screen.getByText(/Mostrando solo VNA-101/)).toBeInTheDocument();
    fireEvent.click(row);
    expect(screen.getByText(/Un color por unidad/)).toBeInTheDocument();
  });

  it("con muchos pedidos la comparación de motores se pide con un botón", async () => {
    const big = { ...PREVIEW, ordersConsidered: 377 };
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => new Response(
      JSON.stringify(String(input).includes("/auto-plan/preview") ? big : { baselineEngine: "HEURISTIC_V1", engines: [] }),
      { status: 200, headers: { "content-type": "application/json" } },
    ));
    vi.stubGlobal("fetch", fetchMock);
    renderDrawer();
    const button = await screen.findByRole("button", { name: "Comparar los tres motores" });
    expect(fetchMock.mock.calls.some(([url]) => String(url).includes("/comparison"))).toBe(false);
    fireEvent.click(button);
    expect(await screen.findByLabelText("Comparando motores")).toBeInTheDocument();
  });

  it("mientras planifica muestra el progreso, no un panel en blanco", async () => {
    vi.stubGlobal("fetch", vi.fn(() => new Promise<Response>(() => {})));
    renderDrawer();
    expect(await screen.findByText(/Planificando con/)).toBeInTheDocument();
  });

  it("sin coordenadas en ninguna parada no hay mapa, solo la tabla", async () => {
    const plain = { ...PREVIEW, origin: null, proposed: [PREVIEW.proposed[1]] };
    vi.stubGlobal("fetch", vi.fn(async (input: RequestInfo | URL) => new Response(
      JSON.stringify(String(input).includes("/auto-plan/preview") ? plain : { baselineEngine: "HEURISTIC_V1", engines: [] }),
      { status: 200, headers: { "content-type": "application/json" } },
    )));
    renderDrawer();
    expect(await screen.findByText("VNA-102")).toBeInTheDocument();
    expect(screen.queryByText("Mapa de la propuesta")).not.toBeInTheDocument();
  });
});
