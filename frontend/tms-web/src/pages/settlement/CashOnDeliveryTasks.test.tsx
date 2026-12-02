import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  canRecordSupplementary, type CodHandIn, type CodHandover, type CodReport, type CodTripDetail,
} from "../../shared/api/cashOnDeliveryApi";

/**
 * «Cobranza en ruta» con V98: los cobros observados (la entrega se deshizo), la sección «Tareas de cobro»
 * del viaje con su cobro de oficina, y la «Rendición complementaria» cuando, tras una liquidación
 * confirmada, quedan efectivo o cheques sin contar.
 */

vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "VN", name: "Valle Norte" },
    hasCapability: () => true,
    hasPermission: () => true,
  }),
}));

vi.mock("../../lib/ui", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/ui")>()),
  confirmDialog: vi.fn(async () => true),
  promptDialog: vi.fn(async () => "x"),
  notifySuccess: vi.fn(),
  notifyError: vi.fn(),
}));

import { CashOnDeliveryPage, handoverLabel } from "./CashOnDeliveryPage";

const TRIP = "22222222-2222-4222-8222-222222222222";

const CONFIRMED: CodHandover = {
  id: "h-1", currency: "PEN", expectedAmount: 300, handedAmount: 300, difference: 0, status: "CONFIRMED", notes: null,
  recordedAt: "2026-11-30T20:00:00Z", recordedByMe: false, confirmedAt: "2026-11-30T21:00:00Z", rejectedAt: null,
  rejectionReason: null, version: 1, supplementNumber: 0,
};

const REPORT: CodReport = {
  from: "2026-11-24", to: "2026-11-30",
  trips: [{
    tripId: TRIP, shipmentNumber: "SH-00000042", planningDate: "2026-11-30", tripStatus: "COMPLETED",
    driverId: "d-1", driverName: "Juan Pérez", carrierId: null, carrierName: null, currency: "PEN",
    ordersWithTerms: 1, ordersDue: 1, due: 150, pending: 0,
    collected: { cash: 380, transfer: 0, yapePlin: 0, check: 0, credit: 0 },
    paid: 380, credit: 0, covered: 380, difference: 0, toHandIn: 380,
    handover: { id: "h-1", status: "CONFIRMED", handedAmount: 300, difference: 0 },
    flaggedCollections: 1, uncounted: 80,
  }],
  totals: [{
    currency: "PEN", trips: 1, due: 150, pending: 0, paid: 380, credit: 0, difference: 0, toHandIn: 380,
    handedConfirmed: 300, handoversPending: 0, tripsWithoutHandover: 0, tripsWithDifference: 0,
  }],
};

const DETAIL: CodTripDetail = {
  tripId: TRIP, shipmentNumber: "SH-00000042", planningDate: "2026-11-30", tripStatus: "COMPLETED",
  driverId: "d-1", driverName: "Juan Pérez", carrierId: null, carrierName: null,
  orders: [{
    orderId: "o-1", orderNumber: "TO-1-R1", customerName: "Bodega Rosita", destinationName: "Bodega Rosita",
    stopId: "s-1", stopSequence: 1, deliveryResult: "FAILED", currency: "PEN", expected: 150, dueOnTrip: 100,
    acceptedMethods: ["CASH"], paid: 50, credit: 0, difference: -100, flaggedCollections: 1,
    collections: [{
      id: "c-1", kind: "COLLECTION", method: "CASH", currency: "PEN", amount: 50, reference: null, notes: null, reason: null,
      collectedAt: "2026-11-30T15:00:00Z", source: "CARRIER_PORTAL", hasVoucher: false, flagged: true, collectionTaskId: null,
    }],
  }],
  tasks: [{
    taskId: "task-1", customerName: "Rosa Quispe", documentType: "INVOICE", documentNumber: "F001-000456",
    destinationName: "Bodega Rosita", stopId: "s-1", stopSequence: 1, currency: "PEN", amount: 350, collectedHere: 330,
    collectedElsewhere: 0, remaining: 20, status: "PARTIAL", assignedHere: true,
    collections: [{
      id: "c-2", kind: "COLLECTION", method: "CASH", currency: "PEN", amount: 330, reference: null, notes: null, reason: null,
      collectedAt: "2026-11-30T15:10:00Z", source: "CARRIER_PORTAL", hasVoucher: false, flagged: false, collectionTaskId: "task-1",
    }],
  }],
  handIn: [{
    currency: "PEN", expectedNow: 380, live: CONFIRMED, history: [], counted: 300, uncounted: 80, confirmed: [CONFIRMED],
  }],
};

function json(body: unknown) {
  return new Response(JSON.stringify(body), { status: 200, headers: { "content-type": "application/json" } });
}

let fetchMock: ReturnType<typeof vi.fn>;

function posts(fragment: string) {
  return fetchMock.mock.calls.filter(([input, init]) =>
    String(input).includes(fragment) && (init as RequestInit | undefined)?.method === "POST");
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter><CashOnDeliveryPage /></MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = String(input);
    if (url.includes("/handovers") && init?.method === "POST") {
      const pending: CodHandover = { ...CONFIRMED, id: "h-2", status: "PENDING", expectedAmount: 80, handedAmount: 80,
        confirmedAt: null, recordedByMe: true, supplementNumber: 1, version: 0 };
      return json({ ...DETAIL, handIn: [{ ...DETAIL.handIn[0], live: pending }] });
    }
    if (url.includes("/collection-tasks/task-1/collections") && init?.method === "POST") return json(DETAIL);
    if (url.includes(`/cash-on-delivery/trips/${TRIP}`)) return json(DETAIL);
    return json(REPORT);
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("«Cobranza en ruta» con tareas de cobro y rendición complementaria", () => {
  it("la fila del viaje avisa de los cobros observados y de lo que queda sin contar", async () => {
    renderPage();
    const row = (await screen.findByRole("button", { name: "SH-00000042" })).closest("tr") as HTMLElement;
    expect(within(row).getByText("1 cobros observados")).toBeInTheDocument();
    expect(within(row).getByText(/Sin contar:/)).toBeInTheDocument();
  });

  it("el detalle marca el cobro observado, lo debido en este viaje y lista las tareas", async () => {
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "SH-00000042" }));
    expect(await screen.findByText("Cobro observado")).toBeInTheDocument();
    expect(screen.getByText(/En este viaje:/)).toBeInTheDocument();
    const tasks = screen.getByRole("table", { name: "Tareas de cobro del viaje" });
    expect(within(tasks).getByText("Factura F001-000456")).toBeInTheDocument();
  });

  it("con una liquidación confirmada y efectivo sin contar, ofrece «Rendición complementaria»", async () => {
    const user = userEvent.setup();
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "SH-00000042" }));
    expect(await screen.findByText("Primera rendición")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Registrar complementaria" })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Rendición complementaria" }));
    await user.type(screen.getByLabelText("Monto contado (PEN)"), "80");
    await user.click(screen.getByRole("button", { name: "Registrar complementaria" }));

    await waitFor(() => expect(posts("/handovers")).toHaveLength(1));
    expect(JSON.parse(String((posts("/handovers")[0][1] as RequestInit).body))).toEqual({ currency: "PEN", handedAmount: 80, notes: null });
    expect(await screen.findByText("Complementaria 1")).toBeInTheDocument();
    // Con una complementaria por confirmar no se ofrece otra.
    expect(screen.queryByRole("button", { name: "Rendición complementaria" })).not.toBeInTheDocument();
  });

  it("registra en oficina el cobro de una tarea por su propio endpoint", async () => {
    const user = userEvent.setup();
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "SH-00000042" }));
    await user.click(await screen.findByRole("combobox", { name: "Pedido o tarea" }));
    await user.click(await screen.findByRole("option", { name: /Tarea · Factura F001-000456/ }));
    await user.type(screen.getByRole("textbox", { name: "Importe" }), "20");
    await user.click(screen.getByRole("button", { name: "Registrar cobro" }));
    await waitFor(() => expect(posts("/collection-tasks/task-1/collections")).toHaveLength(1));
    expect(JSON.parse(String((posts("/collection-tasks/task-1/collections")[0][1] as RequestInit).body)))
      .toEqual({ method: "CASH", amount: 20, currency: "PEN", reference: null });
  });
});

describe("las reglas de la rendición complementaria", () => {
  const base: CodHandIn = { currency: "PEN", expectedNow: 0, live: null, history: [] };

  it("solo con una confirmada, ninguna pendiente y algo sin contar", () => {
    expect(canRecordSupplementary(base)).toBe(false);
    expect(canRecordSupplementary({ ...base, live: CONFIRMED, confirmed: [CONFIRMED], uncounted: 0 })).toBe(false);
    expect(canRecordSupplementary({ ...base, live: CONFIRMED, confirmed: [CONFIRMED], uncounted: 10 })).toBe(true);
    expect(canRecordSupplementary({ ...base, live: { ...CONFIRMED, status: "PENDING" }, confirmed: [CONFIRMED], uncounted: 10 })).toBe(false);
    // Un servidor sin `confirmed` todavía: cuenta la viva confirmada.
    expect(canRecordSupplementary({ ...base, live: CONFIRMED, uncounted: 10 })).toBe(true);
  });

  it("nombra la primera y las complementarias", () => {
    expect(handoverLabel({ supplementNumber: 0 })).toBe("Primera rendición");
    expect(handoverLabel({})).toBe("Primera rendición");
    expect(handoverLabel({ supplementNumber: 2 })).toBe("Complementaria 2");
  });
});
