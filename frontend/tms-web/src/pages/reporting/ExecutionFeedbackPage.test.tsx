import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type {
  ExecutionFindingPage, ExecutionLocationRow, ExecutionSummaryView,
} from "../../shared/api/executionReviewApi";

/**
 * «Retroalimentación de viajes» (fase 1). Lo que se protege: cada pestaña lee su endpoint y pinta los
 * hallazgos con sus nombres en español; el resumen cambia de agrupación; una ubicación con sugerencia
 * se marca y enlaza al maestro; y el CSV se descarga con los filtros del momento.
 */

let permissions: string[] = ["monitoring.transport:read", "fleet.carrier:read", "fleet.driver:read"];
vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "VN", name: "Valle Norte" },
    hasPermission: (permission: string) => permissions.includes(permission),
  }),
}));

const saveDownloadedFile = vi.fn();
vi.mock("../../shared/api/httpClient", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../shared/api/httpClient")>()),
  saveDownloadedFile: (...args: unknown[]) => saveDownloadedFile(...args),
}));

import { ExecutionFeedbackPage } from "./ExecutionFeedbackPage";

const FINDINGS: ExecutionFindingPage = {
  page: 0, size: 50, totalElements: 2,
  content: [
    {
      id: "f-1", type: "LONG_STOP", severity: "WARNING", stopId: null, stopSequence: null, locationId: null,
      locationName: null, startedAt: "2026-12-01T14:10:00Z", endedAt: "2026-12-01T14:45:00Z", durationMinutes: 35,
      latitude: -12.05, longitude: -77.04, distanceM: null, expectedMinutes: null, actualMinutes: null, detail: {},
      tripId: "t-1", shipmentNumber: "SH-00000501", carrierId: "c-1", carrierName: "Transportes Litoral",
      driverId: "d-1", driverName: "Ana Ríos",
    },
    {
      id: "f-2", type: "LOCATION_MISMATCH", severity: "INFO", stopId: "s-2", stopSequence: 2, locationId: "l-2",
      locationName: "Bodega San Martín", startedAt: "2026-12-01T15:20:00Z", endedAt: null, durationMinutes: null,
      latitude: -12.06, longitude: -77.03, distanceM: 640, expectedMinutes: null, actualMinutes: null, detail: {},
      tripId: "t-1", shipmentNumber: "SH-00000501", carrierId: "c-1", carrierName: "Transportes Litoral",
      driverId: "d-1", driverName: "Ana Ríos",
    },
  ],
};

const COUNTS: ExecutionSummaryView["totals"]["countsByType"] = {
  LONG_STOP: 3, SLOW_MOVEMENT: 0, CUSTOMER_WAIT: 2, DEPOT_DELAY: 0, OUT_OF_SEQUENCE: 0, ARRIVAL_NOT_MARKED: 0,
  LOCATION_MISMATCH: 0,
};

const SUMMARY: ExecutionSummaryView = {
  rows: [{
    id: "c-1", name: "Transportes Litoral", trips: 12, reviewedTrips: 10, tripsWithFindings: 4,
    countsByType: COUNTS, minutesLost: 95,
  }],
  totals: {
    id: null, name: null, trips: 12, reviewedTrips: 10, tripsWithFindings: 4,
    countsByType: COUNTS, minutesLost: 95,
  },
};

const LOCATIONS: ExecutionLocationRow[] = [
  {
    locationId: "l-2", code: "CLI-002", name: "Bodega San Martín", latitude: -12.05, longitude: -77.04,
    visits: 6, measuredVisits: 5, medianDistanceM: 640, mismatchVisits: 4,
    suggestedLatitude: -12.055123, suggestedLongitude: -77.036456, plannedServiceMinutes: 15, averageServiceMinutes: 32,
  },
  {
    locationId: "l-3", code: "CLI-003", name: "Ferretería El Sol", latitude: -12.1, longitude: -77.0,
    visits: 3, measuredVisits: 3, medianDistanceM: 40, mismatchVisits: 0,
    suggestedLatitude: null, suggestedLongitude: null, plannedServiceMinutes: 20, averageServiceMinutes: 18,
  },
];

function json(body: unknown) {
  return new Response(JSON.stringify(body), { status: 200, headers: { "content-type": "application/json" } });
}

let fetchMock: ReturnType<typeof vi.fn>;

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter><ExecutionFeedbackPage /></MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  permissions = ["monitoring.transport:read", "fleet.carrier:read", "fleet.driver:read"];
  saveDownloadedFile.mockClear();
  fetchMock = vi.fn(async (input: RequestInfo | URL) => {
    const url = String(input);
    if (url.includes("/execution-review/findings/export")) {
      return new Response("tipo,viaje\nLONG_STOP,SH-00000501\n", {
        status: 200, headers: { "content-type": "text/csv", "content-disposition": "attachment; filename=\"retroalimentacion-viajes.csv\"" },
      });
    }
    if (url.includes("/execution-review/findings")) return json(FINDINGS);
    if (url.includes("/execution-review/summary")) return json(SUMMARY);
    if (url.includes("/execution-review/locations")) return json(LOCATIONS);
    if (url.includes("/fleet/carriers")) {
      return json({ content: [{ id: "c-1", businessName: "Transportes Litoral" }], page: 0, size: 200, totalElements: 1 });
    }
    if (url.includes("/fleet/drivers")) {
      return json({ content: [{ id: "d-1", fullName: "Ana Ríos" }], page: 0, size: 200, totalElements: 1 });
    }
    return json({});
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("ExecutionFeedbackPage", () => {
  it("lista los hallazgos con sus nombres en español y enlaza el viaje", async () => {
    renderPage();
    expect(await screen.findByText("Detención prolongada")).toBeInTheDocument();
    expect(screen.getByText("Ubicación del cliente a verificar")).toBeInTheDocument();
    expect(screen.getByText(/Detenido 35 min fuera de una parada/)).toBeInTheDocument();
    expect(screen.getByText(/llegada a 640 m de la ubicación registrada/)).toBeInTheDocument();
    expect(screen.getAllByRole("link", { name: "SH-00000501" })[0]).toHaveAttribute("href", "/trips/t-1");
    const url = String(fetchMock.mock.calls.find(([u]) => String(u).includes("/execution-review/findings"))![0]);
    expect(url).toContain("dateFrom=");
    expect(url).toContain("page=0");
  });

  it("filtra por tipo de hallazgo y exporta el CSV con los mismos filtros", async () => {
    renderPage();
    await screen.findByText("Detención prolongada");
    fireEvent.mouseDown(screen.getByRole("combobox", { name: "Tipo de hallazgo" }));
    fireEvent.click(await screen.findByRole("option", { name: "Espera en el cliente" }));
    await waitFor(() => expect(fetchMock.mock.calls.some(([u]) => String(u).includes("type=CUSTOMER_WAIT"))).toBe(true));

    fireEvent.click(screen.getByRole("button", { name: /Exportar CSV/ }));
    await waitFor(() => expect(saveDownloadedFile).toHaveBeenCalled());
    const exportUrl = String(fetchMock.mock.calls.find(([u]) => String(u).includes("/findings/export"))![0]);
    expect(exportUrl).toContain("type=CUSTOMER_WAIT");
  });

  it("sin permiso sobre la flota no ofrece los filtros de transportista y conductor", async () => {
    permissions = ["monitoring.transport:read"];
    renderPage();
    await screen.findByText("Detención prolongada");
    expect(screen.queryByRole("combobox", { name: "Transportista" })).not.toBeInTheDocument();
    expect(screen.queryByRole("combobox", { name: "Conductor" })).not.toBeInTheDocument();
  });

  it("resume por transportista y cambia a conductor", async () => {
    renderPage();
    fireEvent.click(await screen.findByRole("tab", { name: "Por transportista / conductor" }));
    const table = await screen.findByRole("table", { name: "Resumen por transportista" });
    const row = within(table).getByText("Transportes Litoral").closest("tr") as HTMLElement;
    expect(within(row).getByText("1 h 35 min")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Conductor" }));
    await waitFor(() => expect(fetchMock.mock.calls.some(([u]) => String(u).includes("groupBy=DRIVER"))).toBe(true));
  });

  it("marca la ubicación mal registrada, sugiere dónde moverla y enlaza al maestro", async () => {
    renderPage();
    fireEvent.click(await screen.findByRole("tab", { name: "Ubicaciones" }));
    expect(await screen.findByText(/1 ubicaciones parecen estar mal registradas/)).toBeInTheDocument();
    const row = screen.getByRole("link", { name: "Bodega San Martín" }).closest("tr") as HTMLElement;
    expect(row).toHaveAttribute("data-suggested", "true");
    expect(within(row).getByText(/Mover a/)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Bodega San Martín" })).toHaveAttribute("href", "/masters/locations?search=CLI-002");
    const fine = screen.getByRole("link", { name: "Ferretería El Sol" }).closest("tr") as HTMLElement;
    expect(fine).not.toHaveAttribute("data-suggested");

    fireEvent.click(screen.getByLabelText("Solo con problemas"));
    await waitFor(() => expect(fetchMock.mock.calls.some(([u]) => String(u).includes("onlyIssues=true"))).toBe(true));
  });
});
