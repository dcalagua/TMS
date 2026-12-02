import type { ReactNode } from "react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { PortalTripDetail, PortalTripSummary } from "../../shared/api/portalApi";
import { portalTripPhase, sendPortalExecution } from "../../shared/api/portalApi";
import { UiHost } from "../../lib/ui";
import { emulatePhoneViewport } from "../../test/phoneViewport";
import { createMemoryStore } from "./offline/memoryStore";
import { PortalOfflineProvider } from "./offline/PortalOfflineProvider";
import { applyOutboxOverlay, hasQueuedStart } from "./offline/overlay";
import type { ExecutionOutboxEntry } from "./offline/types";
import { canStartTrip, parseOdometer, startBlockers } from "./PortalTripStart";
import { defaultSection } from "./PortalTripsPage";

/**
 * ADR-044 en el portal: los viajes «Próximos» (confirmados, aún sin salir, también sin almacén),
 * «Iniciar viaje» con su kilometraje y sus motivos cuando no se puede, y su lugar en la cola sin
 * señal, delante de las llegadas.
 */

const COMPANY = "11111111-1111-4111-8111-111111111111";
const TRIP = "t-1";

let permissions: string[] = ["portal.trip:read", "portal.document:report", "portal.stop:execute", "portal.delivery:report"];

vi.mock("../../shared/company/CompanyContext", () => ({
  CompanyProvider: ({ children }: { children: ReactNode }) => children,
  useCompany: () => ({ selected: { id: COMPANY }, hasPermission: (p: string) => permissions.includes(p) }),
}));

import { PortalTripPage } from "./PortalTripPage";
import { PortalTripsPage } from "./PortalTripsPage";

const SUMMARY: PortalTripSummary = {
  tripId: TRIP, shipmentNumber: "SH-0042", status: "CONFIRMED", phase: "UPCOMING", planningDate: "2026-12-02",
  plannedDepartureAt: "2026-12-02T13:00:00Z", dispatchedAt: null, originName: "CD Lurín",
  vehicleLicensePlate: "ABC-123", driverName: "Juan Pérez", stopCount: 1, documentCount: 0, pendingCount: 0,
  deliveredCount: 0, rejectedCount: 0, notDeliveredCount: 0, returnedCount: 0, orderCount: 1, recordedOrderCount: 0,
};

const UPCOMING: PortalTripDetail = {
  trip: SUMMARY,
  evidenceEnabled: true,
  incidents: [],
  start: { allowed: true, blockers: [], dispatchMode: "MANUAL", loadCheckMode: "OPTIONAL" },
  stops: [{
    stopId: "s-1", sequence: 1, destinationName: "Bodega San Martín", address: "Av. Perú 123", latitude: -12.05,
    longitude: -77.04, documents: [], executionStatus: "PENDING", allowedExecutionTransitions: [],
    actualArrivalAt: null, serviceStartedAt: null, actualDepartureAt: null,
    orders: [{ orderId: "o-1", orderNumber: "TO-1", customerName: "Bodega San Martín", assignedWeightKg: 1000,
      assignedVolumeM3: 10, assignedPallets: 10, delivery: null }],
  }],
};

const ON_ROAD: PortalTripDetail = {
  ...UPCOMING,
  start: null,
  trip: { ...SUMMARY, status: "IN_TRANSIT", phase: "ON_ROAD", dispatchedAt: "2026-12-02T13:05:00Z" },
};

let detail: PortalTripDetail;
let startResponse: () => Promise<Response>;
let fetchMock: ReturnType<typeof vi.fn>;
let store: ReturnType<typeof createMemoryStore>;

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

function serve(trips: PortalTripSummary[] = [SUMMARY]) {
  fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
    if (url.includes("/start")) return startResponse();
    if (url.includes("/messages")) return json({ tripId: TRIP, shipmentNumber: "SH-0042", unreadCount: 0, photosEnabled: true, messages: [] });
    if (url.includes("/load-check")) return json({ tripId: TRIP, mode: detail.start?.loadCheckMode ?? "OPTIONAL", check: null, photosEnabled: true });
    if (url.includes("/location-proposals")) return json([]);
    if (/\/portal\/trips(\?|$)/.test(url)) return json(trips);
    void init;
    return json(detail);
  });
  vi.stubGlobal("fetch", fetchMock);
}

function posts(fragment: string): [string, RequestInit][] {
  return (fetchMock.mock.calls as [string, RequestInit][])
    .filter(([url, init]) => init?.method === "POST" && url.includes(fragment));
}

function headerOf(init: RequestInit, name: string): string | null {
  return new Headers(init.headers).get(name);
}

function renderAt(path: string) {
  return render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <PortalOfflineProvider userId="u-1" store={store} send={() => Promise.reject(new TypeError("Failed to fetch"))}>
        <MemoryRouter initialEntries={[path]}>
          <Routes>
            <Route path="/portal" element={<PortalTripsPage />} />
            <Route path="/portal/trips/:tripId" element={<PortalTripPage />} />
          </Routes>
        </MemoryRouter>
        <UiHost />
      </PortalOfflineProvider>
    </QueryClientProvider>,
  );
}

function startEntry(state: ExecutionOutboxEntry["state"] = "PENDING"): ExecutionOutboxEntry {
  return {
    id: "e-start", userId: "u-1", companyId: COMPANY, tripId: TRIP, kind: "EXECUTION", idempotencyKey: "k-start",
    action: { type: "START", startedAt: "2026-12-02T13:02:00.000Z", odometerKm: 125430 },
    title: "Inicio del viaje", reportedAt: "2026-12-02T13:02:00.000Z", createdAt: "2026-12-02T13:02:00.000Z",
    attempts: 0, lastError: null, state, nextAttemptAt: "2099-01-01T00:00:00.000Z", shipmentNumber: "SH-0042",
  };
}

beforeEach(() => {
  emulatePhoneViewport(390);
  permissions = ["portal.trip:read", "portal.document:report", "portal.stop:execute", "portal.delivery:report"];
  store = createMemoryStore();
  detail = UPCOMING;
  startResponse = async () => json(ON_ROAD);
  serve();
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("reglas de «Iniciar viaje»", () => {
  it("los motivos salen en orden y la carga en cola ya cuenta como hecha", () => {
    const start = { allowed: false, blockers: ["LOAD_CHECK_REQUIRED", "NO_DRIVER"] as const, dispatchMode: "MANUAL" as const,
      loadCheckMode: "REQUIRED" as const };
    expect(startBlockers({ ...start, blockers: [...start.blockers] }, false)).toEqual(["NO_DRIVER", "LOAD_CHECK_REQUIRED"]);
    expect(startBlockers({ ...start, blockers: [...start.blockers] }, true)).toEqual(["NO_DRIVER"]);
    // Solo faltaba la carga, y ya está en la cola: se puede iniciar (sale después de la carga).
    expect(canStartTrip({ ...start, blockers: ["LOAD_CHECK_REQUIRED"] }, true, true)).toBe(true);
    expect(canStartTrip({ ...start, blockers: ["LOAD_CHECK_REQUIRED"] }, false, true)).toBe(false);
    expect(canStartTrip({ allowed: true, blockers: [], dispatchMode: "HYBRID", loadCheckMode: "OFF" }, false, false)).toBe(false);
    expect(canStartTrip(null, true, true)).toBe(false);
  });

  it("el kilometraje es opcional, admite coma y rechaza lo que no es un número", () => {
    expect(parseOdometer("")).toBeNull();
    expect(parseOdometer(" 125 430 ")).toBe(125430);
    expect(parseOdometer("12,5")).toBe(12.5);
    expect(parseOdometer("-3")).toBeUndefined();
    expect(parseOdometer("abc")).toBeUndefined();
  });

  it("la sección de una copia antigua sin `phase` se deduce del estado", () => {
    expect(portalTripPhase({ status: "READY_FOR_DISPATCH" })).toBe("UPCOMING");
    expect(portalTripPhase({ status: "IN_TRANSIT" })).toBe("ON_ROAD");
    expect(portalTripPhase({ status: "COMPLETED" })).toBe("FINISHED");
    expect(defaultSection({ UPCOMING: 2, ON_ROAD: 0, FINISHED: 5 })).toBe("UPCOMING");
    expect(defaultSection({ UPCOMING: 2, ON_ROAD: 1, FINISHED: 5 })).toBe("ON_ROAD");
  });

  it("el envío es un POST a /start con su Idempotency-Key, la posición solo si hay las dos", async () => {
    await sendPortalExecution(COMPANY, TRIP, { type: "START", startedAt: "2026-12-02T13:02:00.000Z", latitude: -12.1,
      longitude: null, odometerKm: 10 }, "k-1");
    const [url, init] = posts("/start")[0];
    expect(url).toContain(`/portal/trips/${TRIP}/start`);
    expect(headerOf(init, "Idempotency-Key")).toBe("k-1");
    expect(JSON.parse(String(init.body))).toEqual({ startedAt: "2026-12-02T13:02:00.000Z", odometerKm: 10 });
  });

  it("un inicio en cola enseña el viaje en ruta, con sus paradas ya trabajables", () => {
    const shown = applyOutboxOverlay(UPCOMING, [startEntry()]);
    expect(shown.trip.status).toBe("IN_TRANSIT");
    expect(shown.startPendingSync).toBe(true);
    expect(shown.start).toBeNull();
    expect(shown.stops[0].allowedExecutionTransitions).toEqual(["ARRIVED", "SKIPPED", "FAILED"]);
    expect(hasQueuedStart([startEntry()], TRIP)).toBe(true);
    // Rechazado por el servidor: el viaje sigue «Próximo».
    expect(applyOutboxOverlay(UPCOMING, [startEntry("FAILED")]).trip.status).toBe("CONFIRMED");
    expect(hasQueuedStart([startEntry("FAILED")], TRIP)).toBe(false);
  });
});

describe("«Mis viajes» en tres secciones", () => {
  it("separa Próximos, En ruta y Finalizados, y abre sola la que tiene un viaje en ruta", async () => {
    const user = userEvent.setup();
    serve([
      SUMMARY,
      { ...SUMMARY, tripId: "t-2", shipmentNumber: "SH-0043", status: "IN_TRANSIT", phase: "ON_ROAD",
        dispatchedAt: "2026-12-02T12:00:00Z" },
      { ...SUMMARY, tripId: "t-3", shipmentNumber: "SH-0041", status: "COMPLETED", phase: "FINISHED",
        dispatchedAt: "2026-12-01T12:00:00Z" },
    ]);
    renderAt("/portal");

    const tabs = await screen.findByRole("tablist", { name: "Secciones de mis viajes" });
    expect(within(tabs).getByRole("tab", { name: /En ruta/ })).toHaveAttribute("aria-selected", "true");
    expect(screen.getByRole("button", { name: "Abrir viaje SH-0043" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Abrir viaje SH-0042" })).not.toBeInTheDocument();

    await user.click(within(tabs).getByRole("tab", { name: /Próximos/ }));
    const upcoming = screen.getByRole("button", { name: "Abrir viaje SH-0042" });
    expect(within(upcoming).getByText(/^Sale /)).toBeInTheDocument();

    await user.click(within(tabs).getByRole("tab", { name: /Finalizados/ }));
    expect(screen.getByRole("button", { name: "Abrir viaje SH-0041" })).toBeInTheDocument();
  });

  it("guarda de antemano el detalle de los próximos, para abrirlos sin señal", async () => {
    renderAt("/portal");
    await screen.findByRole("button", { name: "Abrir viaje SH-0042" });
    await waitFor(async () => expect(await store.getSnapshot("u-1", COMPANY, `trip:${TRIP}`)).not.toBeNull());
  });
});

describe("un viaje próximo en el portal", () => {
  it("«Iniciar viaje» pide confirmar con el kilometraje y envía el inicio con su Idempotency-Key", async () => {
    const user = userEvent.setup();
    renderAt(`/portal/trips/${TRIP}`);

    const card = await screen.findByLabelText("Iniciar viaje");
    await user.click(within(card).getByRole("button", { name: "Iniciar viaje" }));
    const dialog = await screen.findByRole("dialog");
    await user.type(within(dialog).getByLabelText("Kilometraje al salir (opcional)"), "125430");
    await user.click(within(dialog).getByRole("button", { name: "Iniciar viaje" }));

    await waitFor(() => expect(posts("/start")).toHaveLength(1));
    const [url, init] = posts("/start")[0];
    expect(url).toContain(`/portal/trips/${TRIP}/start`);
    expect(headerOf(init, "Idempotency-Key")).toMatch(/[0-9a-f-]{36}/);
    expect(JSON.parse(String(init.body))).toMatchObject({ odometerKm: 125430 });
    expect(JSON.parse(String(init.body)).startedAt).toEqual(expect.any(String));
  });

  it("con el botón apagado dice por qué", async () => {
    detail = { ...UPCOMING, start: { allowed: false, blockers: ["EXTERNAL_CONFIRMATION_REQUIRED", "LOAD_CHECK_REQUIRED"],
      dispatchMode: "EXTERNAL_REQUIRED", loadCheckMode: "REQUIRED" } };
    serve();
    renderAt(`/portal/trips/${TRIP}`);

    expect(await screen.findByText("La empresa exige la confirmación del almacén/ERP para despachar")).toBeInTheDocument();
    expect(screen.getByText("Confirma la carga antes de iniciar")).toBeInTheDocument();
    const card = screen.getByLabelText("Iniciar viaje");
    expect(within(card).getByRole("button", { name: "Iniciar viaje" })).toBeDisabled();
  });

  it("el inicio deshabilitado por la empresa también se explica", async () => {
    detail = { ...UPCOMING, start: { allowed: false, blockers: ["DRIVER_START_DISABLED"], dispatchMode: "MANUAL",
      loadCheckMode: "OFF" } };
    serve();
    renderAt(`/portal/trips/${TRIP}`);
    expect(await screen.findByText("El inicio de viaje por el conductor está deshabilitado")).toBeInTheDocument();
  });

  it("sin respuesta del servidor, el inicio queda en la cola y el viaje se ve en ruta pendiente de sincronizar", async () => {
    const user = userEvent.setup();
    startResponse = async () => { throw new TypeError("Failed to fetch"); };
    renderAt(`/portal/trips/${TRIP}`);

    const card = await screen.findByLabelText("Iniciar viaje");
    await user.click(within(card).getByRole("button", { name: "Iniciar viaje" }));
    const dialog = await screen.findByRole("dialog");
    await user.click(within(dialog).getByRole("button", { name: "Iniciar viaje" }));

    await waitFor(async () => {
      const queued = await store.listOutbox("u-1");
      expect(queued).toHaveLength(1);
      expect(queued[0]).toMatchObject({ kind: "EXECUTION", tripId: TRIP, action: { type: "START" } });
    });
    expect(await screen.findByText("En ruta (pendiente de sincronizar)")).toBeInTheDocument();
  });
});
