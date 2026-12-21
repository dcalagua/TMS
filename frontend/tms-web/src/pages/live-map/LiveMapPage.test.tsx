import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import type { LiveFleet, LiveTripDetail, LiveVehicle } from "../../shared/api/liveFleetApi";
import type { DelayRiskTrips } from "../../shared/api/delayRiskApi";

/**
 * «Mapa en vivo» (ADR-033) con la API simulada: la lista ordenada por urgencia con los contadores
 * por estado, el filtro por estado, el panel del vehículo con su próxima parada y ETA, el enlace al
 * viaje, y la pausa de la actualización automática.
 */

vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "DEMO", name: "Demo" },
    hasCapability: () => true,
    hasPermission: () => true,
  }),
}));

const ON_TIME: LiveVehicle = {
  tripId: "trip-1", shipmentNumber: "SH-00000001", tripStatus: "IN_TRANSIT", carrierId: "car-1",
  carrierName: "Transportes Andinos", vehiclePlate: "ABC-123", driverName: "Juan Quispe", departedAt: null,
  state: "ON_TIME", signal: "LIVE", scheduleState: "ON_TIME",
  position: { latitude: -12.05, longitude: -77.04, recordedAt: new Date().toISOString(), source: "carrier-portal",
    speedKph: 32, headingDegrees: 180, ageSeconds: 5 },
  nextStop: { stopId: "s-1", sequence: 1, name: "Bodega San Martín", latitude: -12.1, longitude: -77.03,
    executionStatus: "PENDING", windowStart: "08:00:00", windowEnd: "18:00:00", etaAt: "2026-12-01T15:30:00Z",
    etaBasis: "LIVE_POSITION", etaSource: "FALLBACK", minutesLate: 0 },
  stopsDone: 0, stopsTotal: 2, openIncidents: 0, vehicleHasGps: false, stoppedSince: null, stoppedMinutes: null,
};
const LATE: LiveVehicle = {
  ...ON_TIME, tripId: "trip-2", shipmentNumber: "SH-00000002", vehiclePlate: "XYZ-987", state: "LATE",
  scheduleState: "LATE", nextStop: { ...ON_TIME.nextStop!, minutesLate: 25 }, openIncidents: 1,
};
const FLEET: LiveFleet = {
  generatedAt: new Date().toISOString(), staleAfterSeconds: 600, refreshSeconds: 25,
  totals: { total: 2, onTime: 1, atRisk: 0, late: 1, noSignal: 0, unknown: 0 },
  vehicles: [ON_TIME, LATE],
};
const DETAIL: LiveTripDetail = {
  vehicle: ON_TIME,
  origin: { name: "CD Lima", latitude: -12, longitude: -77 },
  stops: [{ stopId: "s-1", sequence: 1, name: "Bodega San Martín", address: null, latitude: -12.1, longitude: -77.03,
    executionStatus: "PENDING", windowStart: null, windowEnd: null, plannedEtaAt: null, actualArrivalAt: null,
    actualDepartureAt: null }],
  track: [],
  nextStopOrders: [{ orderId: "o-1", orderNumber: "TO-1", customerName: "Bodega San Martín SAC" }],
};

const fetchLiveFleet = vi.fn(async () => FLEET);
const fetchLiveFleetTrip = vi.fn(async () => DETAIL);
vi.mock("../../shared/api/liveFleetApi", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../shared/api/liveFleetApi")>()),
  fetchLiveFleet: () => fetchLiveFleet(),
  fetchLiveFleetTrip: () => fetchLiveFleetTrip(),
}));

// ADR-036: el riesgo de retraso predicho del viaje atrasado.
const RISK: DelayRiskTrips = {
  date: "2026-12-01", generatedAt: new Date().toISOString(),
  model: { provenance: "HISTORY", sampleSize: 240, lateCount: 60, baseRate: 0.25, fittedAt: null, windowFrom: null,
    windowTo: null, minSamples: 30 },
  trips: [{
    tripId: "trip-2", shipmentNumber: "SH-00000002", tripStatus: "IN_TRANSIT", carrierName: "Transportes Andinos",
    probability: 0.72, band: "HIGH", expectedDelayMinutes: 18, provenance: "HISTORY", sampleSize: 240,
    worstStopId: "s-1",
    worstStopSequence: 1, worstStopName: "Bodega San Martín", runningDelayMinutes: 12, liveEstimate: true,
    factors: [
      { code: "CARRIER_ZONE", value: "x", label: "Zona Norte", secondaryLabel: "Transportes Andinos", lateRate: 0.4,
        sampleSize: 25, weight: 0.9, minutes: null, ratio: null },
      { code: "LEG_SLOWNESS", value: "SLOWER", label: "Bodega San Martín", secondaryLabel: null, lateRate: 0.35,
        sampleSize: 40, weight: 0.4, minutes: null, ratio: 1.25 },
    ],
    stops: [],
  }],
};
const fetchDelayRiskTrips = vi.fn(async () => RISK);
vi.mock("../../shared/api/delayRiskApi", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../shared/api/delayRiskApi")>()),
  fetchDelayRiskTrips: () => fetchDelayRiskTrips(),
}));

// «Pedir ubicación al conductor»: el mensaje sale por el chat del viaje, tras confirmar.
const sendTripMessage = vi.fn(async () => ({ messages: [] }));
vi.mock("../../shared/api/driverAppApi", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../shared/api/driverAppApi")>()),
  sendTripMessage: (...args: unknown[]) => (sendTripMessage as unknown as (...a: unknown[]) => unknown)(...args),
}));
const confirmDialog = vi.fn(async () => true);
vi.mock("../../lib/ui", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/ui")>()),
  confirmDialog: (...args: unknown[]) => (confirmDialog as unknown as (...a: unknown[]) => unknown)(...args),
  toast: vi.fn(),
}));

import { LiveMapPage } from "./LiveMapPage";
import { axe } from "../../a11y/axe";

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter><LiveMapPage /></MemoryRouter>
    </QueryClientProvider>,
  );
}

describe("LiveMapPage", () => {
  it("lista la flota con lo urgente primero y cuenta por estado", async () => {
    renderPage();
    const list = await screen.findByRole("list", { name: "Vehículos en ruta" });
    await waitFor(() => expect(list.querySelectorAll("li")).toHaveLength(2));
    expect(list.querySelectorAll("li")[0]).toHaveTextContent("XYZ-987");
    expect(screen.getByRole("button", { name: /Atrasado · 1/ })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /A tiempo · 1/ })).toBeInTheDocument();
    expect(screen.getByRole("application", { name: "Mapa de la flota en ruta" })).toBeInTheDocument();
  });

  it("marca «Detenido N min» en la lista y en el panel cuando el camión no se mueve", async () => {
    const user = userEvent.setup();
    const stopped = { ...ON_TIME, stoppedSince: new Date(Date.now() - 25 * 60000).toISOString(), stoppedMinutes: 25 };
    fetchLiveFleet.mockResolvedValueOnce({ ...FLEET, vehicles: [stopped, LATE] });
    fetchLiveFleetTrip.mockResolvedValueOnce({ ...DETAIL, vehicle: stopped });
    renderPage();
    const list = await screen.findByRole("list", { name: "Vehículos en ruta" });
    await waitFor(() => expect(within(list).getByText("Detenido 25 min")).toBeInTheDocument());
    // El otro camión se mueve: sin chip.
    expect(within(list).getAllByText(/Detenido/)).toHaveLength(1);
    await user.click(await within(list).findByRole("button", { name: /ABC-123/ }));
    // El panel reemplaza a la lista y repite el aviso junto a la última posición.
    expect(await screen.findByText("Última posición")).toBeInTheDocument();
    expect(screen.getByText("Detenido 25 min")).toBeInTheDocument();
  });

  it("filtra por estado desde los contadores", async () => {
    const user = userEvent.setup();
    renderPage();
    const list = await screen.findByRole("list", { name: "Vehículos en ruta" });
    await waitFor(() => expect(list.querySelectorAll("li")).toHaveLength(2));
    await user.click(screen.getByRole("button", { name: /Atrasado · 1/ }));
    expect(list.querySelectorAll("li")).toHaveLength(1);
  });

  it("abre el panel del vehículo con su próxima parada, ETA y acceso al viaje", async () => {
    const user = userEvent.setup();
    renderPage();
    const list = await screen.findByRole("list", { name: "Vehículos en ruta" });
    await user.click(await within(list).findByRole("button", { name: /ABC-123/ }));
    expect(await screen.findByText(/estimada desde la última posición/)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Ver viaje y línea de tiempo/ })).toHaveAttribute("href", "/trips/trip-1");
    await waitFor(() => expect(screen.getByRole("button", { name: /Compartir seguimiento/ })).toBeEnabled());
    await user.click(screen.getByRole("button", { name: "Volver a la lista" }));
    expect(await screen.findByRole("list", { name: "Vehículos en ruta" })).toBeInTheDocument();
  });

  it("pinta la insignia de riesgo del camión y explica los factores en su panel (ADR-036)", async () => {
    const user = userEvent.setup();
    renderPage();
    const list = await screen.findByRole("list", { name: "Vehículos en ruta" });
    const badge = await within(list).findByLabelText("Riesgo de retraso 72 % · Riesgo alto");
    expect(badge).toHaveTextContent("72 %");
    expect(badge).toHaveAttribute("data-band", "HIGH");
    // El camión sin predicción no lleva insignia.
    expect(within(list).getAllByLabelText(/Riesgo de retraso/)).toHaveLength(1);

    await user.click(within(list).getByRole("button", { name: /XYZ-987/ }));
    expect(await screen.findByTestId("delay-risk-summary")).toHaveTextContent(
      "Riesgo de retraso 72 % · factores: Transportes Andinos llega tarde a Zona Norte el 40 % de las veces; "
        + "tramo 25 % más lento que lo planificado");
    expect(screen.getByText(/Aprendido de 240 paradas/)).toBeInTheDocument();
  });

  it("dice de dónde viene la posición: el celular del conductor", async () => {
    const user = userEvent.setup();
    renderPage();
    const list = await screen.findByRole("list", { name: "Vehículos en ruta" });
    await user.click(await within(list).findByRole("button", { name: /ABC-123/ }));
    expect(await screen.findByText("Celular del conductor")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Pedir ubicación al conductor" })).not.toBeInTheDocument();
  });

  it("un camión sin GPS y sin señal: se pide la ubicación al conductor por el chat, con confirmación", async () => {
    const silent: LiveVehicle = {
      ...ON_TIME, tripId: "trip-3", shipmentNumber: "SH-00000003", vehiclePlate: "NOG-001", state: "NO_SIGNAL",
      signal: "NONE", position: null, vehicleHasGps: false,
    };
    fetchLiveFleet.mockImplementation(async () => ({ ...FLEET, vehicles: [silent] }));
    fetchLiveFleetTrip.mockImplementation(async () => ({ ...DETAIL, vehicle: silent }));
    try {
      const user = userEvent.setup();
      renderPage();
      const list = await screen.findByRole("list", { name: "Vehículos en ruta" });
      await user.click(await within(list).findByRole("button", { name: /NOG-001/ }));
      expect(await screen.findByText("Camión sin GPS: depende del celular")).toBeInTheDocument();
      await user.click(screen.getByRole("button", { name: "Pedir ubicación al conductor" }));
      await waitFor(() => expect(sendTripMessage).toHaveBeenCalledTimes(1));
      expect(confirmDialog).toHaveBeenCalled();
      const [companyId, tripId, input] = sendTripMessage.mock.calls[0] as unknown as [string, string, { body: string }];
      expect(companyId).toBe("company-1");
      expect(tripId).toBe("trip-3");
      expect(input.body).toBe("Por favor, comparte tu ubicación desde la app: el camión no está enviando posición.");
    } finally {
      fetchLiveFleet.mockImplementation(async () => FLEET);
      fetchLiveFleetTrip.mockImplementation(async () => DETAIL);
    }
  });

  it("pausa y reanuda la actualización automática", async () => {
    const user = userEvent.setup();
    renderPage();
    await screen.findByRole("list", { name: "Vehículos en ruta" });
    await user.click(screen.getByRole("button", { name: "Pausar" }));
    expect(screen.getByText("Actualización en pausa")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Reanudar" }));
    expect(screen.queryByText("Actualización en pausa")).not.toBeInTheDocument();
  });
});

// E3: barrida de accesibilidad de las pantallas nuevas. axe cubre una parte de la WCAG (nombres,
// etiquetas, roles, ARIA); el contraste y el orden de foco se miran en el navegador.
describe("accesibilidad (axe)", () => {
  it("no tiene violaciones detectables con los datos cargados", async () => {
    const { container } = renderPage();
    await screen.findByText("XYZ-987");
    expect(await axe(container)).toHaveNoViolations();
  });
});
