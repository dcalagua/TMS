import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { CodReport, CodTripDetail, CodTripRow } from "../../shared/api/cashOnDeliveryApi";

/**
 * «Cobranza en ruta» (V93, ADR-041), con la API simulada en `fetch`. Lo que se protege: los totales por
 * moneda, el signo de la diferencia (negativo = faltante), la exportación a Excel con el periodo, y los
 * cuatro ojos de la liquidación —quien contó no puede confirmar, y confirmar pasa por el diálogo—.
 */

let capabilities = ["CASH_ON_DELIVERY_VIEW", "CASH_ON_DELIVERY_RECORD", "CASH_ON_DELIVERY_CONFIRM"];
vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "VN", name: "Valle Norte" },
    hasCapability: (c: string) => capabilities.includes(c),
    hasPermission: () => true,
  }),
}));

const confirmDialog = vi.fn(async () => true);
const promptDialog = vi.fn(async () => "Conteo equivocado" as string | null);
vi.mock("../../lib/ui", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/ui")>()),
  confirmDialog: (...args: unknown[]) => confirmDialog(...(args as [])),
  promptDialog: (...args: unknown[]) => promptDialog(...(args as [])),
  notifySuccess: vi.fn(),
  notifyError: vi.fn(),
}));

const saveDownloadedFile = vi.fn();
vi.mock("../../shared/api/httpClient", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../shared/api/httpClient")>()),
  saveDownloadedFile: (...args: unknown[]) => saveDownloadedFile(...args),
}));

import { CashOnDeliveryPage, totalsOf } from "./CashOnDeliveryPage";

const TRIP = "22222222-2222-4222-8222-222222222222";

const ROW: CodTripRow = {
  tripId: TRIP, shipmentNumber: "SH-00000042", planningDate: "2026-11-30", tripStatus: "COMPLETED",
  driverId: "d-1", driverName: "Juan Pérez", carrierId: null, carrierName: null, currency: "PEN",
  ordersWithTerms: 3, ordersDue: 3, due: 450, pending: 0,
  collected: { cash: 300, transfer: 0, yapePlin: 100, check: 0, credit: 0 },
  paid: 400, credit: 0, covered: 400, difference: -50, toHandIn: 300,
  handover: { id: "h-1", status: "PENDING", handedAmount: 290, difference: -10 },
  tasks: 0, flaggedCollections: 0, uncounted: 0,
};

const REPORT: CodReport = {
  from: "2026-11-24", to: "2026-11-30", trips: [ROW],
  totals: [{
    currency: "PEN", trips: 1, due: 450, pending: 0, paid: 400, credit: 0, difference: -50, toHandIn: 300,
    handedConfirmed: 0, handoversPending: 1, tripsWithoutHandover: 0, tripsWithDifference: 1, flaggedCollections: 0,
  }],
};

function detail(recordedByMe: boolean): CodTripDetail {
  return {
    tripId: TRIP, shipmentNumber: "SH-00000042", planningDate: "2026-11-30", tripStatus: "COMPLETED",
    driverId: "d-1", driverName: "Juan Pérez", carrierId: null, carrierName: null,
    orders: [{
      orderId: "o-1", orderNumber: "TO-1", customerName: "Bodega Rosita", destinationName: "Bodega Rosita",
      stopId: "s-1", stopSequence: 1, deliveryResult: "DELIVERED", currency: "PEN", expected: 150,
      acceptedMethods: ["CASH", "YAPE_PLIN"], paid: 100, credit: 0, difference: -50, dueOnTrip: 150, flaggedCollections: 0,
      collections: [{
        id: "c-1", kind: "COLLECTION", method: "YAPE_PLIN", currency: "PEN", amount: 100, reference: "OP-9",
        notes: null, reason: null, collectedAt: "2026-11-30T15:00:00Z", source: "CARRIER_PORTAL", hasVoucher: true,
        flagged: false, collectionTaskId: null,
      }],
    }],
    handIn: [{
      currency: "PEN", expectedNow: 300, history: [], counted: 300, uncounted: 0, confirmed: [],
      live: {
        id: "h-1", currency: "PEN", expectedAmount: 300, handedAmount: 290, difference: -10, status: "PENDING",
        notes: null, recordedAt: "2026-11-30T20:00:00Z", recordedByMe, confirmedAt: null, rejectedAt: null,
        rejectionReason: null, version: 0, supplementNumber: 0,
      },
    }],
    tasks: [],
  };
}

function json(body: unknown) {
  return new Response(JSON.stringify(body), { status: 200, headers: { "content-type": "application/json" } });
}

let fetchMock: ReturnType<typeof vi.fn>;
let recordedByMe = false;

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter><CashOnDeliveryPage /></MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  capabilities = ["CASH_ON_DELIVERY_VIEW", "CASH_ON_DELIVERY_RECORD", "CASH_ON_DELIVERY_CONFIRM"];
  recordedByMe = false;
  confirmDialog.mockClear();
  saveDownloadedFile.mockClear();
  fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = String(input);
    if (url.includes("/cash-on-delivery/export")) {
      return new Response("orderNumber,expected\nTO-1,150\n", { status: 200, headers: { "content-type": "text/csv" } });
    }
    if (url.includes("/handovers/h-1/confirm") && init?.method === "POST") {
      const next = detail(false);
      const confirmed = { ...next.handIn[0].live, status: "CONFIRMED", confirmedAt: "2026-11-30T21:00:00Z" };
      return json({ ...next, handIn: [{ ...next.handIn[0], live: confirmed, confirmed: [confirmed], counted: 300 }] });
    }
    if (url.includes(`/cash-on-delivery/trips/${TRIP}`)) return json(detail(recordedByMe));
    return json(REPORT);
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("CashOnDeliveryPage", () => {
  it("pinta los totales por moneda y la diferencia con su signo: negativo es faltante", async () => {
    renderPage();
    expect(await screen.findByText("Cobranza en ruta")).toBeInTheDocument();
    expect(screen.getByText(/mueve dinero/)).toBeInTheDocument();
    expect(screen.getAllByText("Esperado").length).toBeGreaterThan(0);
    const row = screen.getByText("SH-00000042").closest("tr") as HTMLElement;
    expect(within(row).getByText("-50,00 PEN · Faltante")).toBeInTheDocument();
    expect(within(row).getByText("Por confirmar")).toBeInTheDocument();
  });

  it("exporta a Excel lo que el servidor da en CSV, con el periodo", async () => {
    renderPage();
    await screen.findByText("SH-00000042");
    fireEvent.click(screen.getByRole("button", { name: "Exportar a Excel" }));
    await waitFor(() => expect(saveDownloadedFile).toHaveBeenCalledTimes(1));
    const call = fetchMock.mock.calls.map(([input]) => new URL(String(input)))
      .find((url) => url.pathname.endsWith("/cash-on-delivery/export"));
    expect(call?.searchParams.get("from")).toMatch(/^\d{4}-\d{2}-\d{2}$/);
    const [file, fallback] = saveDownloadedFile.mock.calls[0] as [{ blob: Blob }, string];
    expect(file.blob.type).toBe("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    expect(fallback).toBe("cobranza.xlsx");
  });

  it("quien contó la caja no puede confirmarla: el botón queda deshabilitado con la explicación", async () => {
    recordedByMe = true;
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "SH-00000042" }));
    const confirm = await screen.findByRole("button", { name: "Confirmar liquidación" });
    expect(confirm).toBeDisabled();
    expect(screen.getByText("Otra persona debe confirmar: tú registraste el conteo.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Rechazar" })).toBeEnabled();
  });

  it("otra persona confirma pasando por el diálogo, con la versión que vio", async () => {
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "SH-00000042" }));
    fireEvent.click(await screen.findByRole("button", { name: "Confirmar liquidación" }));
    await waitFor(() => expect(confirmDialog).toHaveBeenCalledTimes(1));
    await waitFor(() => {
      const call = fetchMock.mock.calls.find(([input]) => String(input).includes("/handovers/h-1/confirm"));
      expect(call).toBeDefined();
      expect(JSON.parse(String((call?.[1] as RequestInit).body))).toEqual({ version: 0 });
    });
    expect(await screen.findByText("Confirmada")).toBeInTheDocument();
  });

  it("el detalle del viaje lista cada cobro con su referencia y su voucher", async () => {
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "SH-00000042" }));
    expect(await screen.findByText(/^Yape\/Plin \+.*100/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Ver voucher" })).toBeInTheDocument();
  });

  it("sin permiso de registrar ni confirmar, el detalle es de solo lectura", async () => {
    capabilities = ["CASH_ON_DELIVERY_VIEW"];
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "SH-00000042" }));
    await screen.findByText("Pedidos");
    expect(screen.queryByRole("button", { name: "Confirmar liquidación" })).not.toBeInTheDocument();
    expect(screen.queryByText("Registrar en oficina")).not.toBeInTheDocument();
  });
});

describe("las cuentas de la pantalla", () => {
  it("los totales filtrados suman en decimal exacto, no en coma flotante (F-10)", () => {
    const [total] = totalsOf([
      { ...ROW, due: 0.1, paid: 0.1, difference: 0 },
      { ...ROW, tripId: "t-2", due: 0.2, paid: 0.2, difference: 0 },
    ]);
    expect(total.due).toBe(0.3);
    expect(total.paid).toBe(0.3);
  });

  it("los totales de las filas filtradas suman como el servidor", () => {
    const [total] = totalsOf([ROW, { ...ROW, tripId: "t-2", difference: 0, handover: null, toHandIn: 100 }]);
    expect(total).toMatchObject({ trips: 2, due: 900, difference: -50, handoversPending: 1, tripsWithoutHandover: 1, tripsWithDifference: 1 });
  });
});
