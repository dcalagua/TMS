import type { ReactNode } from "react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { PortalTripDetail } from "../../shared/api/portalApi";
import type { TripLoadCheck, TripMessageThread } from "../../shared/api/driverAppApi";
import { buildLoadCheckFormData, buildMessageFormData } from "../../shared/api/driverAppApi";
import { UiHost } from "../../lib/ui";
import { emulatePhoneViewport } from "../../test/phoneViewport";
import { createMemoryStore } from "./offline/memoryStore";
import { PortalOfflineProvider } from "./offline/PortalOfflineProvider";
import { orderingKey } from "./offline/outboxEngine";
import { applyOutboxOverlay } from "./offline/overlay";
import { isDocumentEntry, isDriverEntry, type DriverOutboxEntry, type ExecutionOutboxEntry } from "./offline/types";
import { checklistOf, validateLoadCheck } from "./PortalLoadCheck";
import { mergeQueuedMessages } from "./PortalTripChat";

/**
 * V82: la paridad con la app del conductor en el portal — el chat con la oficina, la confirmación
 * de carga antes de la primera parada y «Corregir ubicación del cliente» — en el teléfono, con y
 * sin señal.
 */

const COMPANY = "11111111-1111-4111-8111-111111111111";
const TRIP = "t-1";

let permissions: string[] = ["portal.trip:read", "portal.document:report", "portal.stop:execute", "portal.delivery:report"];

vi.mock("../../shared/company/CompanyContext", () => ({
  CompanyProvider: ({ children }: { children: ReactNode }) => children,
  useCompany: () => ({ selected: { id: COMPANY }, hasPermission: (p: string) => permissions.includes(p) }),
}));

import { PortalTripPage } from "./PortalTripPage";

const DETAIL: PortalTripDetail = {
  trip: {
    tripId: TRIP, shipmentNumber: "SH-0042", status: "IN_TRANSIT", planningDate: "2026-10-12",
    dispatchedAt: "2026-10-12T12:00:00Z", originName: "CD Lurín", vehicleLicensePlate: "ABC-123", driverName: "Juan",
    stopCount: 1, documentCount: 0, pendingCount: 0, deliveredCount: 0, rejectedCount: 0, notDeliveredCount: 0,
    returnedCount: 0,
  },
  evidenceEnabled: true,
  incidents: [],
  stops: [{
    stopId: "s-1", sequence: 1, destinationName: "Bodega San Martín", address: "Av. Perú 123", latitude: -12.05,
    longitude: -77.04, documents: [],
    executionStatus: "PENDING", allowedExecutionTransitions: ["ARRIVED", "SKIPPED", "FAILED"],
    actualArrivalAt: null, serviceStartedAt: null, actualDepartureAt: null,
    orders: [{
      orderId: "o-1", orderNumber: "TO-1", customerName: "Bodega San Martín", assignedWeightKg: 1000,
      assignedVolumeM3: 10, assignedPallets: 10, delivery: null,
      lines: [{ orderLineId: "l-1", lineNumber: 1, materialCode: "SKU-100", materialDescription: "Cemento",
        quantity: 100, uom: "UN", unitWeightKg: 10 }],
    }],
  }],
};

const THREAD: TripMessageThread = {
  tripId: TRIP, shipmentNumber: "SH-0042", unreadCount: 1, photosEnabled: true,
  messages: [{ id: "m-1", authorSide: "OFFICE", authorName: "Despacho", body: "¿Cómo va la ruta?", hasPhoto: false,
    sentAt: "2026-10-12T13:00:00Z", readAt: null, mine: false }],
};

let loadCheck: TripLoadCheck;
let fetchMock: ReturnType<typeof vi.fn>;
let store: ReturnType<typeof createMemoryStore>;

function json(body: unknown) {
  return new Response(JSON.stringify(body), { status: 200, headers: { "content-type": "application/json" } });
}

/** Un servidor que contesta cada ruta con su forma. */
function serve() {
  fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
    if (url.includes("/messages")) return json(THREAD);
    if (url.includes("/load-check")) {
      if (init?.method === "POST") {
        loadCheck = { ...loadCheck, check: { id: "c-1", outcome: "CONFIRMED", notes: null, hasPhoto: false,
          checkedAt: new Date().toISOString(), checkedByName: "Juan", tripExceptionId: null, discrepancies: [] } };
      }
      return json(loadCheck);
    }
    if (url.includes("/location-proposal")) return json(init?.method === "POST" ? { id: "p-1", status: "PENDING" } : []);
    return json(DETAIL);
  });
  vi.stubGlobal("fetch", fetchMock);
}

function posts(fragment: string): [string, RequestInit][] {
  return (fetchMock.mock.calls as [string, RequestInit][])
    .filter(([url, init]) => init?.method === "POST" && url.includes(fragment));
}

function renderTrip() {
  return render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <PortalOfflineProvider userId="u-1" store={store} send={() => Promise.reject(new TypeError("Failed to fetch"))}>
        <MemoryRouter initialEntries={[`/portal/trips/${TRIP}`]}>
          <Routes>
            <Route path="/portal/trips/:tripId" element={<PortalTripPage />} />
          </Routes>
        </MemoryRouter>
        <UiHost />
      </PortalOfflineProvider>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  emulatePhoneViewport(390);
  permissions = ["portal.trip:read", "portal.document:report", "portal.stop:execute", "portal.delivery:report"];
  store = createMemoryStore();
  loadCheck = { tripId: TRIP, mode: "OPTIONAL", check: null, photosEnabled: true };
  serve();
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("V82 en el portal del transportista", () => {
  it("el chat enseña lo de la oficina con su insignia y envía con su Idempotency-Key", async () => {
    const user = userEvent.setup();
    renderTrip();

    const tab = await screen.findByRole("tab", { name: /Chat con oficina/ });
    await waitFor(() => expect(within(tab).getByText("1")).toBeInTheDocument());
    await user.click(tab);
    expect(await screen.findByText("¿Cómo va la ruta?")).toBeInTheDocument();
    // Verlo lo marca leído en el servidor.
    await waitFor(() => expect(posts("/messages/read")).toHaveLength(1));

    await user.type(screen.getByRole("textbox", { name: "Mensaje a la oficina" }), "Voy con 10 minutos de atraso");
    await user.click(screen.getByRole("button", { name: "Enviar" }));

    await waitFor(() => expect(posts(`/portal/trips/${TRIP}/messages`).filter(([url]) => !url.endsWith("/read"))).toHaveLength(1));
    const [, init] = posts(`/portal/trips/${TRIP}/messages`).find(([url]) => !url.endsWith("/read"))!;
    expect((init.headers as Record<string, string>)["Idempotency-Key"]).toMatch(/^[0-9a-f-]{36}$/);
    expect((init.body as FormData).get("body")).toBe("Voy con 10 minutos de atraso");
  });

  it("sin señal el mensaje queda en la cola del teléfono y se enseña «Pendiente de sincronizar»", async () => {
    await store.putSnapshot("u-1", COMPANY, `trip:${TRIP}`, DETAIL, new Date().toISOString());
    await store.putSnapshot("u-1", COMPANY, `messages:${TRIP}`, THREAD, new Date().toISOString());
    vi.spyOn(navigator, "onLine", "get").mockReturnValue(false);
    const user = userEvent.setup();
    renderTrip();

    await user.click(await screen.findByRole("tab", { name: /Chat con oficina/ }));
    await user.type(await screen.findByRole("textbox", { name: "Mensaje a la oficina" }), "Sin señal en la sierra");
    await user.click(screen.getByRole("button", { name: "Enviar" }));

    expect(await screen.findByText("Sin señal en la sierra")).toBeInTheDocument();
    expect(screen.getAllByText("Pendiente de sincronizar").length).toBeGreaterThan(0);
    const queued = await store.listOutbox("u-1");
    expect(queued).toHaveLength(1);
    expect(queued[0].kind).toBe("DRIVER");
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("con la carga obligatoria «Llegué» no sale: abre la confirmación, y confirmada la envía con su clave", async () => {
    loadCheck = { ...loadCheck, mode: "REQUIRED" };
    const user = userEvent.setup();
    renderTrip();

    expect(await screen.findByText(/Es obligatorio en esta empresa/)).toBeInTheDocument();
    const stop = await screen.findByRole("listitem", { name: "Bodega San Martín" });
    await user.click(within(stop).getByRole("button", { name: "Llegué" }));
    expect(posts("/arrive")).toHaveLength(0);

    const sheet = await screen.findByRole("dialog", { name: "Confirmar la carga" });
    expect(within(sheet).getByText(/100 UN · SKU-100/)).toBeInTheDocument();
    // Sin revisar el pedido no se confirma.
    await user.click(within(sheet).getByRole("button", { name: "Confirmar carga completa" }));
    expect(await within(sheet).findByText("Marca cada pedido como revisado o anota su diferencia.")).toBeInTheDocument();

    await user.click(within(sheet).getByRole("checkbox", { name: "Pedido TO-1 revisado" }));
    await user.click(within(sheet).getByRole("button", { name: "Confirmar carga completa" }));

    await waitFor(() => expect(posts("/load-check")).toHaveLength(1));
    const [, init] = posts("/load-check")[0];
    expect((init.headers as Record<string, string>)["Idempotency-Key"]).toMatch(/^[0-9a-f-]{36}$/);
    expect(JSON.parse((init.body as FormData).get("discrepancies") as string)).toEqual([]);
    expect((await screen.findAllByText("Carga confirmada")).length).toBeGreaterThan(0);
  });

  it("«Corregir ubicación del cliente» manda la posición del teléfono como propuesta", async () => {
    Object.defineProperty(navigator, "geolocation", {
      configurable: true,
      value: {
        getCurrentPosition: (ok: PositionCallback) => ok({
          coords: { latitude: -12.0461234, longitude: -77.0428765, accuracy: 8.4 },
        } as GeolocationPosition),
      },
    });
    try {
      const user = userEvent.setup();
      renderTrip();

      const stop = await screen.findByRole("listitem", { name: "Bodega San Martín" });
      await user.click(within(stop).getByRole("button", { name: "Corregir ubicación del cliente" }));
      await user.type(await screen.findByRole("textbox"), "Portón azul");
      await user.click(screen.getByRole("button", { name: "Enviar ubicación" }));

      await waitFor(() => expect(posts("/stops/s-1/location-proposal")).toHaveLength(1));
      const [, init] = posts("/stops/s-1/location-proposal")[0];
      const body = JSON.parse(init.body as string);
      expect(body).toMatchObject({ latitude: -12.046123, longitude: -77.042877, accuracyM: 8.4, note: "Portón azul" });
      expect((init.headers as Record<string, string>)["Idempotency-Key"]).toMatch(/^[0-9a-f-]{36}$/);
    } finally {
      Reflect.deleteProperty(navigator, "geolocation");
    }
  });
});

describe("V82: reglas y contratos sin pantalla", () => {
  const entry: DriverOutboxEntry = {
    id: "d-1", userId: "u-1", companyId: COMPANY, tripId: TRIP, kind: "DRIVER", idempotencyKey: "k-1",
    action: { type: "LOAD_CHECK", input: { checkedAt: "2026-10-12T13:00:00Z", notes: null, discrepancies: [], photo: null } },
    title: "Carga confirmada", reportedAt: "2026-10-12T13:00:00Z", createdAt: "2026-10-12T13:00:00Z", attempts: 0,
    lastError: null, state: "PENDING", nextAttemptAt: null, shipmentNumber: "SH-0042",
  };
  const arrival: ExecutionOutboxEntry = {
    ...entry, id: "x-1", kind: "EXECUTION",
    action: { type: "STOP", stopId: "s-1", transition: "arrive", occurredAt: "2026-10-12T13:05:00Z" },
  };

  it("una acción del conductor va en la misma fila que las paradas del viaje: la carga sale antes que la llegada", () => {
    expect(isDriverEntry(entry)).toBe(true);
    expect(isDocumentEntry(entry)).toBe(false);
    expect(orderingKey(entry)).toBe(orderingKey(arrival));
  });

  it("las paradas no se pintan con una acción del conductor en la cola", () => {
    const shown = applyOutboxOverlay(DETAIL, [entry]);
    expect(shown.stops[0].executionStatus).toBe("PENDING");
    expect(shown.incidents).toHaveLength(0);
  });

  it("el chat junta lo del servidor y lo de la cola en el orden en que se escribió", () => {
    const queued: DriverOutboxEntry = { ...entry, action: { type: "MESSAGE",
      input: { body: "Llegando", sentAt: "2026-10-12T12:30:00Z", photo: null } } };
    const merged = mergeQueuedMessages(THREAD, [queued]);
    expect(merged.map((message) => message.body)).toEqual(["Llegando", "¿Cómo va la ruta?"]);
    expect(merged[0].pendingSync).toBe(true);
  });

  it("la carga exige cada pedido revisado o con diferencia, y cada diferencia con motivo", () => {
    const orders = checklistOf(applyOutboxOverlay(DETAIL, []).stops);
    expect(orders).toHaveLength(1);
    expect(validateLoadCheck(orders, new Set(), [])).not.toBeNull();
    expect(validateLoadCheck(orders, new Set(["o-1"]), [])).toBeNull();
    const draft = { key: "1", orderId: "o-1", orderLineId: "l-1", kind: "MISSING" as const, quantity: "5", reason: "" };
    expect(validateLoadCheck(orders, new Set(), [draft])).toBe("Cuenta qué pasa con cada diferencia.");
    expect(validateLoadCheck(orders, new Set(), [{ ...draft, reason: "Faltan 5", quantity: "-1" }]))
      .toBe("Las cantidades deben ser mayores que cero.");
    expect(validateLoadCheck(orders, new Set(), [{ ...draft, reason: "Faltan 5" }])).toBeNull();
  });

  it("los cuerpos multipart nombran las partes del contrato", () => {
    const message = buildMessageFormData({ body: " Hola ", sentAt: "2026-10-12T13:00:00Z", photo: new Blob(["x"], { type: "image/jpeg" }) });
    expect(message.get("body")).toBe("Hola");
    expect(message.get("sentAt")).toBe("2026-10-12T13:00:00Z");
    expect(message.get("photo")).toBeInstanceOf(Blob);
    const check = buildLoadCheckFormData({ checkedAt: "2026-10-12T13:00:00Z", notes: "ok", photo: null,
      discrepancies: [{ orderId: "o-1", orderLineId: null, kind: "DAMAGED", quantity: 2, reason: "Cajas rotas" }] });
    expect(JSON.parse(check.get("discrepancies") as string)[0]).toMatchObject({ kind: "DAMAGED", reason: "Cajas rotas" });
    expect(check.get("photo")).toBeNull();
  });
});
