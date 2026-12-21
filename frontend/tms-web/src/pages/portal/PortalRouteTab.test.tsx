import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { PortalRoute, StopSequencePreview } from "../../shared/api/driverRouteApi";
import { decodePolyline, googleMapsUrl, wazeUrl, whatsAppUrl } from "../../shared/api/driverRouteApi";
import { createMemoryStore } from "./offline/memoryStore";
import { PortalOfflineProvider } from "./offline/PortalOfflineProvider";
import { composeOrder, moveStop, pendingIds } from "./driverRoute";

/**
 * «Mapa y orden» del portal (ADR-045): el mapa con sus paradas y la nota de líneas rectas, la navegación
 * por parada (Google Maps, Waze, WhatsApp, llamar), y el cambio de orden - solo con el viaje en ruta y con
 * señal - con el impacto del servidor antes de guardar o de enviar la propuesta.
 */

const COMPANY = "11111111-1111-4111-8111-111111111111";
const TRIP = "t-1";

const confirmDialog = vi.fn(async () => true);
vi.mock("../../lib/ui", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/ui")>()),
  confirmDialog: (...args: unknown[]) => confirmDialog(...(args as [])),
  notifySuccess: vi.fn(),
  notifyError: vi.fn(),
}));

import { PortalRouteTab } from "./PortalRouteTab";

function stop(id: string, sequence: number, name: string, latitude: number, overrides: Partial<PortalRoute["stops"][number]> = {}) {
  return {
    stopId: id, sequence, status: "PENDING" as const, movable: true, locationCode: null, locationName: name,
    address: `Av. ${name}`, latitude, longitude: -77, windowStart: "09:00:00", windowEnd: "12:00:00",
    contactName: null, contactPhone: null, plannedArrivalAt: null,
    eta: { arrivalAt: "2026-12-02T15:30:00Z", departureAt: "2026-12-02T15:45:00Z", source: "FALLBACK" as const,
      missesWindow: false, basis: "LIVE" as const },
    ...overrides,
  };
}

const ON_ROAD: PortalRoute = {
  tripId: TRIP, shipmentNumber: "SH-0042", status: "IN_TRANSIT", phase: "ON_ROAD", tripVersion: 7,
  origin: { name: "CD Lurín", latitude: -12, longitude: -77 },
  stops: [
    stop("s-1", 1, "Cliente Lejos", -12.2, { status: "COMPLETED", movable: false }),
    stop("s-2", 2, "Cliente Medio", -12.12, { contactPhone: "987 654 321", contactName: "Rosa" }),
    stop("s-3", 3, "Cliente Cerca", -12.05),
  ],
  position: { latitude: -12.19, longitude: -77, recordedAt: "2026-12-02T15:00:00Z" },
  start: { source: "LAST_STOP", label: "Cliente Lejos", latitude: -12.2, longitude: -77, at: "2026-12-02T15:00:00Z" },
  legs: [], distanceKm: 40, provenance: "ESTIMATE", geometry: null, sequenceSource: null, sequenceChangedAt: null,
  reorder: { mode: "FREE", allowed: true, blockers: [], requiresApproval: false, proposal: null },
};

const PREVIEW: StopSequencePreview = {
  tripId: TRIP, tripVersion: 7, mode: "FREE", requiresApproval: false, changed: true, provenance: "ESTIMATE",
  start: { source: "LAST_STOP", label: "Cliente Lejos", latitude: -12.2, longitude: -77, at: "2026-12-02T15:00:00Z" },
  before: { stopIds: ["s-2", "s-3"], distanceKm: 26.6, drivingMinutes: 50, totalMinutes: 80, windowViolations: 0,
    unscheduledStops: 0, stops: [] },
  after: { stopIds: ["s-3", "s-2"], distanceKm: 29.3, drivingMinutes: 55, totalMinutes: 85, windowViolations: 1,
    unscheduledStops: 0, stops: [] },
  deltaKm: 2.7, deltaMinutes: 5, windowsNewlyAtRisk: ["s-2"],
};

let route: PortalRoute;
let fetchMock: ReturnType<typeof vi.fn>;

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

function serve() {
  fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
    if (url.includes("/stop-sequence/preview")) return json(PREVIEW);
    if (url.includes("/stop-sequence") && init?.method === "PUT") {
      return json({ outcome: route.reorder.requiresApproval ? "PROPOSED" : "APPLIED", proposalId: null,
        route: { ...route, tripVersion: 8 } });
    }
    if (url.includes("/route")) return json(route);
    return json({});
  });
  vi.stubGlobal("fetch", fetchMock);
}

function calls(fragment: string, method: string): [string, RequestInit][] {
  return (fetchMock.mock.calls as [string, RequestInit][])
    .filter(([url, init]) => (init?.method ?? "GET") === method && url.includes(fragment));
}

function renderTab(canReorder = true) {
  return render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <PortalOfflineProvider userId="u-1" store={createMemoryStore()} send={() => Promise.reject(new TypeError("x"))}>
        <PortalRouteTab companyId={COMPANY} tripId={TRIP} canReorder={canReorder} />
      </PortalOfflineProvider>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  route = ON_ROAD;
  confirmDialog.mockClear();
  serve();
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("reglas del orden", () => {
  it("las fijas quedan delante y las pendientes se mueven entre sí", () => {
    expect(pendingIds(ON_ROAD)).toEqual(["s-2", "s-3"]);
    expect(moveStop(["s-2", "s-3"], "s-3", -1)).toEqual(["s-3", "s-2"]);
    expect(moveStop(["s-2", "s-3"], "s-2", -1)).toEqual(["s-2", "s-3"]);
    expect(composeOrder(ON_ROAD, ["s-3", "s-2"]).map((s) => s.stopId)).toEqual(["s-1", "s-3", "s-2"]);
  });

  it("enlaces de navegación y de WhatsApp", () => {
    expect(googleMapsUrl(-12.05, -77.04)).toBe("https://www.google.com/maps/dir/?api=1&destination=-12.05,-77.04");
    expect(wazeUrl(-12.05, -77.04)).toBe("https://waze.com/ul?ll=-12.05,-77.04&navigate=yes");
    expect(whatsAppUrl("987 654 321")).toBe("https://wa.me/51987654321");
    expect(whatsAppUrl("+593 99 123 4567")).toBe("https://wa.me/593991234567");
    expect(whatsAppUrl("12")).toBeNull();
    expect(whatsAppUrl(null)).toBeNull();
  });

  it("decodifica polyline6 (y polyline5)", () => {
    // El ejemplo de la documentación de Google, a 5 y a 6 decimales.
    expect(decodePolyline("_p~iF~ps|U_ulLnnqC_mqNvxq`@", 5)).toEqual([[38.5, -120.2], [40.7, -120.95], [43.252, -126.453]]);
    expect(decodePolyline("_izlhA~rlgdF_{geC~ywl@", 6)).toEqual([[38.5, -120.2], [40.7, -120.95]]);
  });
});

describe("«Mapa y orden»", () => {
  it("dibuja el mapa, avisa de las líneas rectas y ofrece la navegación de cada parada", async () => {
    renderTab();
    expect(await screen.findByRole("application", { name: "Mapa de la ruta" })).toBeInTheDocument();
    expect(screen.getByText(/Líneas rectas: no siguen las calles/)).toBeInTheDocument();
    const medio = screen.getByRole("listitem", { name: "Cliente Medio" });
    expect(within(medio).getByRole("link", { name: "Abrir Cliente Medio en Google Maps" }))
      .toHaveAttribute("href", "https://www.google.com/maps/dir/?api=1&destination=-12.12,-77");
    expect(within(medio).getByRole("link", { name: "Abrir Cliente Medio en Waze" }))
      .toHaveAttribute("href", "https://waze.com/ul?ll=-12.12,-77&navigate=yes");
    expect(within(medio).getByRole("link", { name: "WhatsApp a 987 654 321" }))
      .toHaveAttribute("href", "https://wa.me/51987654321");
    expect(within(medio).getByRole("link", { name: "Llamar a 987 654 321" })).toHaveAttribute("href", "tel:987654321");
    expect(within(medio).getByText(/llegada aprox\./)).toBeInTheDocument();
    expect(within(screen.getByRole("listitem", { name: "Cliente Lejos" })).getByText("Atendida")).toBeInTheDocument();
  });

  it("con la línea por calles no habla de líneas rectas", async () => {
    route = { ...ON_ROAD, geometry: { encoding: "polyline6", polyline: "_izlhA~rlgdF_{geC~ywl@", provider: "OSRM_DRIVING" } };
    renderTab();
    expect(await screen.findByText(/Recorrido por calles/)).toBeInTheDocument();
  });

  it("FREE: sube una parada, ve el impacto del servidor y guarda con versión e Idempotency-Key", async () => {
    const user = userEvent.setup();
    renderTab();
    await user.click(await screen.findByRole("button", { name: "Cambiar orden" }));
    // La atendida no se mueve.
    expect(within(screen.getByRole("listitem", { name: "Cliente Lejos" })).queryByRole("button")).toBeNull();
    expect(screen.getByRole("button", { name: "Ver impacto" })).toBeDisabled();
    await user.click(screen.getByRole("button", { name: "Subir Cliente Cerca" }));
    await user.click(screen.getByRole("button", { name: "Ver impacto" }));

    const impact = await screen.findByRole("region", { name: "Impacto del nuevo orden" });
    expect(within(impact).getByText(/Recorrido: 26,6 km → 29,3 km/)).toBeInTheDocument();
    expect(within(impact).getByText("Llegarías fuera de ventana a: Cliente Medio")).toBeInTheDocument();
    expect(JSON.parse(String(calls("/stop-sequence/preview", "POST")[0][1].body))).toEqual({ stopIds: ["s-3", "s-2"] });

    await user.click(screen.getByRole("button", { name: "Guardar orden" }));
    await waitFor(() => expect(calls("/stop-sequence", "PUT")).toHaveLength(1));
    expect(confirmDialog).toHaveBeenCalledTimes(1);
    const [, init] = calls("/stop-sequence", "PUT")[0];
    expect(JSON.parse(String(init.body))).toEqual({ stopIds: ["s-3", "s-2"], tripVersion: 7 });
    expect(new Headers(init.headers).get("Idempotency-Key")).toMatch(/[0-9a-f-]{36}/);
  });

  it("APPROVAL: el botón envía una propuesta; una pendiente se anuncia", async () => {
    route = { ...ON_ROAD, reorder: { ...ON_ROAD.reorder, mode: "APPROVAL", requiresApproval: true,
      proposal: { id: "p-1", status: "PENDING", stopIds: ["s-3", "s-2"], createdAt: "2026-12-02T15:10:00Z",
        decidedAt: null, decisionReason: null } } };
    const user = userEvent.setup();
    renderTab();
    expect(await screen.findByText(/Enviaste un nuevo orden a la oficina/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Proponer otro orden" }));
    await user.click(screen.getByRole("button", { name: "Bajar Cliente Medio" }));
    await user.click(screen.getByRole("button", { name: "Ver impacto" }));
    await user.click(await screen.findByRole("button", { name: "Enviar propuesta" }));
    await waitFor(() => expect(calls("/stop-sequence", "PUT")).toHaveLength(1));
  });

  it("una propuesta rechazada enseña el motivo", async () => {
    route = { ...ON_ROAD, reorder: { ...ON_ROAD.reorder, mode: "APPROVAL", requiresApproval: true,
      proposal: { id: "p-1", status: "REJECTED", stopIds: [], createdAt: "2026-12-02T15:10:00Z",
        decidedAt: "2026-12-02T15:12:00Z", decisionReason: "El cliente cierra a las 11" } } };
    renderTab();
    expect(await screen.findByText("La oficina rechazó tu orden")).toBeInTheDocument();
    expect(screen.getByText("El cliente cierra a las 11")).toBeInTheDocument();
  });

  it("antes de salir, o sin permiso, no se ofrece cambiar el orden", async () => {
    route = { ...ON_ROAD, status: "CONFIRMED", phase: "UPCOMING",
      stops: ON_ROAD.stops.map((s) => ({ ...s, movable: false })),
      reorder: { ...ON_ROAD.reorder, allowed: false, blockers: ["NOT_ON_ROAD"] } };
    renderTab();
    expect(await screen.findByText(/El orden se puede cambiar cuando el viaje esté en ruta/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Cambiar orden" })).toBeNull();
  });

  it("DISABLED lo dice", async () => {
    route = { ...ON_ROAD, reorder: { ...ON_ROAD.reorder, mode: "DISABLED", allowed: false, blockers: ["DISABLED"] } };
    renderTab();
    expect(await screen.findByText("En esta empresa sigues el orden de la oficina.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Cambiar orden" })).toBeNull();
  });

  it("sin señal: no pide la ruta y dice que hace falta conexión", async () => {
    vi.spyOn(navigator, "onLine", "get").mockReturnValue(false);
    renderTab();
    expect(await screen.findByText(/Sin conexión\. El mapa y el orden de las paradas necesitan señal/)).toBeInTheDocument();
    expect(calls("/route", "GET")).toHaveLength(0);
    expect(screen.queryByRole("button", { name: "Cambiar orden" })).toBeNull();
  });
});
