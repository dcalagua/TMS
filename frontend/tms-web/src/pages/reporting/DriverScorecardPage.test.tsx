import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { DriverScoreRow, DriverScorecardTripsView, DriverScorecardView } from "../../shared/api/driverScorecardApi";

/**
 * Scorecard de conductores (ADR-041 §2). Lo que se protege: el ranking sigue el puesto del backend, un
 * porcentaje `null` se pinta «—» y nunca 0%, la cobranza solo aparece para quien puede verla, «Ver
 * viajes» pide el detalle del conductor, y el Excel sale en el navegador.
 */

vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({ selected: { id: "company-1", code: "VN", name: "Valle Norte" } }),
}));

const saveDownloadedFile = vi.fn();
vi.mock("../../shared/api/httpClient", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../shared/api/httpClient")>()),
  saveDownloadedFile: (...args: unknown[]) => saveDownloadedFile(...args),
}));

import { DriverScorecardPage, byRank } from "./DriverScorecardPage";

function driver(overrides: Partial<DriverScoreRow>): DriverScoreRow {
  return {
    driverId: "d-1", driverCode: "C-01", driverName: "Ana Ríos", carrierId: null, carrierName: null,
    trips: 10, stops: 120, arrivalsMeasured: 100, arrivalsOnTime: 97, onTimePercent: 97,
    windowsMeasured: 100, windowsHit: 90, inWindowPercent: 90, deliveries: 120, delivered: 115, partial: 3, failed: 2,
    notAttempted: 0, deliverySuccessPercent: 95.8, failureReasons: [{ reason: "CUSTOMER_CLOSED", count: 2 }],
    loadChecks: 10, loadChecksWithDiscrepancy: 1, loadDiscrepancyLines: 2, podHandovers: 118, podWithPhoto: 118,
    podWithSignature: 110, podComplete: 110, podCompletePercent: 93.2, surveys: 20, surveyAverage: 4.6,
    kmTripsMeasured: 8, plannedKm: 800, drivenKm: 860, kmDeviationPercent: 7.5,
    cod: [{ currency: "PEN", orders: 80, due: 12000, covered: 11950, difference: -50 }], score: 92.4, rank: 1,
    ...overrides,
  };
}

function report(overrides: Partial<DriverScorecardView> = {}): DriverScorecardView {
  return {
    from: "2026-11-01", to: "2026-11-30", days: 30, generatedAt: "2026-11-30T20:00:00Z", codVisible: true,
    drivers: [
      // Llega desordenado: la pantalla ordena por el puesto del backend.
      driver({ driverId: "d-3", driverName: "Sin Medir", rank: null, score: null, onTimePercent: null, arrivalsMeasured: 0,
        inWindowPercent: null, windowsMeasured: 0, deliverySuccessPercent: null, deliveries: 0, podCompletePercent: null,
        podHandovers: 0, surveyAverage: null, surveys: 0, failureReasons: [], cod: [], kmTripsMeasured: 0, kmDeviationPercent: null }),
      driver({ driverId: "d-2", driverName: "Luis Paz", rank: 2, score: 80.1, carrierId: "c-1", carrierName: "Transportes Litoral" }),
      driver({}),
    ],
    carriers: [
      { carrierId: null, carrierName: null, drivers: 2, trips: 20, stops: 240, onTimePercent: 97, inWindowPercent: 90,
        deliverySuccessPercent: 95.8, podCompletePercent: 93.2, surveyAverage: 4.6, score: 92.4 },
      { carrierId: "c-1", carrierName: "Transportes Litoral", drivers: 1, trips: 10, stops: 120, onTimePercent: null,
        inWindowPercent: null, deliverySuccessPercent: null, podCompletePercent: null, surveyAverage: null, score: null },
    ],
    ...overrides,
  };
}

const TRIPS: DriverScorecardTripsView = {
  driverId: "d-1", driverName: "Ana Ríos", from: "2026-11-01", to: "2026-11-30", truncated: false,
  trips: [{
    tripId: "t-1", shipmentNumber: "SH-00000777", planningDate: "2026-11-30", status: "COMPLETED", stops: 12,
    arrivalsMeasured: 12, arrivalsOnTime: 11, delivered: 11, partial: 1, failed: 0, podHandovers: 12, podComplete: 12,
    plannedKm: 80, drivenKm: 86, surveyAverage: 5, loadDiscrepancy: true,
  }],
};

function json(body: unknown) {
  return new Response(JSON.stringify(body), { status: 200, headers: { "content-type": "application/json" } });
}

let fetchMock: ReturnType<typeof vi.fn>;
let current = report();

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter><DriverScorecardPage /></MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  current = report();
  saveDownloadedFile.mockClear();
  fetchMock = vi.fn(async (input: RequestInfo | URL) => {
    const url = String(input);
    if (url.includes("/reporting/driver-scorecard/trips")) return json(TRIPS);
    return json(current);
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("DriverScorecardPage", () => {
  it("ordena por el puesto del backend; los que no tienen puesto van al final", async () => {
    renderPage();
    const table = await screen.findByRole("table", { name: "Ranking de conductores" });
    const names = within(table).getAllByRole("row").slice(1).map((row) => within(row).getAllByRole("cell")[1].textContent);
    expect(names[0]).toContain("Ana Ríos");
    expect(names[1]).toContain("Luis Paz");
    expect(names[2]).toContain("Sin Medir");
  });

  it("un porcentaje sin denominador es «—», nunca 0%", async () => {
    renderPage();
    const row = (await screen.findByText("Sin Medir")).closest("tr") as HTMLElement;
    expect(within(row).getAllByText("—").length).toBeGreaterThanOrEqual(5);
    expect(within(row).queryByText(/^0\s?%$/)).not.toBeInTheDocument();
  });

  it("la cobranza solo aparece para quien puede verla", async () => {
    current = report({ codVisible: false, drivers: report().drivers.map((row) => ({ ...row, cod: null })) });
    renderPage();
    await screen.findByRole("table", { name: "Ranking de conductores" });
    expect(screen.queryByText("Cobranza")).not.toBeInTheDocument();
  });

  it("«Ver viajes» pide el detalle del conductor y enlaza cada viaje", async () => {
    renderPage();
    const table = await screen.findByRole("table", { name: "Ranking de conductores" });
    const row = within(table).getByText("Ana Ríos").closest("tr") as HTMLElement;
    fireEvent.click(within(row).getByRole("button", { name: /Ver viajes/ }));
    const link = await screen.findByRole("link", { name: "SH-00000777" });
    expect(link).toHaveAttribute("href", "/trips/t-1");
    const call = fetchMock.mock.calls.map(([input]) => String(input)).find((url) => url.includes("/driver-scorecard/trips"));
    expect(call).toContain("driverId=d-1");
    expect(within(link.closest("tr") as HTMLElement).getByText("Carga con diferencias")).toBeInTheDocument();
  });

  it("la vista por transportista agrupa sus conductores", async () => {
    renderPage();
    await screen.findByRole("table", { name: "Ranking de conductores" });
    fireEvent.click(screen.getByRole("tab", { name: "Por transportista" }));
    const table = screen.getByRole("table", { name: "Por transportista" });
    expect(within(table).getByText("Transportes Litoral")).toBeInTheDocument();
    expect(within(table).getByText("Flota propia")).toBeInTheDocument();
  });

  it("exporta el ranking a Excel desde el navegador", async () => {
    renderPage();
    await screen.findByRole("table", { name: "Ranking de conductores" });
    fireEvent.click(screen.getByRole("button", { name: "Exportar a Excel" }));
    await waitFor(() => expect(saveDownloadedFile).toHaveBeenCalledTimes(1));
    const [file] = saveDownloadedFile.mock.calls[0] as [{ blob: Blob; fileName: string }];
    expect(file.blob.type).toBe("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    expect(file.fileName).toBe("scorecard-conductores-2026-11-01-2026-11-30.xlsx");
  });

  it("byRank: puestos primero, luego por nombre", () => {
    const a = driver({ rank: null, driverName: "Zoe" });
    const b = driver({ rank: null, driverName: "Abel" });
    const c = driver({ rank: 3 });
    expect([a, b, c].sort(byRank).map((row) => row.driverName)).toEqual(["Ana Ríos", "Abel", "Zoe"]);
  });
});
