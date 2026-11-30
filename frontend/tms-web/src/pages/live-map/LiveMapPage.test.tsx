import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import type { LiveFleet, LiveTripDetail, LiveVehicle } from "../../shared/api/liveFleetApi";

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
  stopsDone: 0, stopsTotal: 2, openIncidents: 0,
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

import { LiveMapPage } from "./LiveMapPage";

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
