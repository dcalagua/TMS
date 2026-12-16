import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { PortalCashSummary } from "../../shared/api/portalApi";
import { formatMoney } from "../../lib/locale";
import { emulatePhoneViewport } from "../../test/phoneViewport";
import { createMemoryStore } from "./offline/memoryStore";
import { PortalOfflineProvider } from "./offline/PortalOfflineProvider";

vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({ selected: { id: "company-1" }, hasPermission: () => true, hasCapability: () => false }),
}));

import { PortalCashSummaryPage, localToday } from "./PortalCashSummaryPage";

/**
 * «Mi caja» (V98): lo cobrado del día por moneda y medio, lo que hay que rendir y si la oficina ya lo
 * contó, viaje por viaje y parada por parada. Se pide con la fecha elegida.
 */

/** El texto del nodo llega con los espacios normalizados; el importe formateado trae uno duro. */
const money = (value: number) => formatMoney(value, "PEN").replace(/\s/g, " ");

const METHODS = { cash: 300, transfer: 0, yapePlin: 50, check: 0, credit: 0 };

const SUMMARY: PortalCashSummary = {
  date: "2026-12-02",
  scope: "DRIVER",
  totals: [{
    currency: "PEN", byMethod: METHODS, paid: 350, credit: 0, toHandIn: 300, handedIn: 200, pendingHandIn: 100,
    stillToCollect: 40,
  }],
  trips: [{
    tripId: "trip-1", shipmentNumber: "SH-00000042", tripStatus: "IN_TRANSIT", driverName: "Juan Pérez",
    currencies: [{
      currency: "PEN", byMethod: METHODS, paid: 350, credit: 0, toHandIn: 300, stillToCollect: 40,
      handover: { status: "PENDING", expectedAmount: 300, handedAmount: 200, outstanding: 100 },
    }],
    stops: [{
      stopId: "s-1", sequence: 1, destinationName: "Bodega Rosita",
      items: [
        { kind: "ORDER", id: "o-1", label: "TO-00000042", customerName: "Bodega Rosita", currency: "PEN", amount: 150,
          collectedHere: 150, remaining: 0, deliveryResult: "DELIVERED",
          collections: [{ method: "CASH", amount: 150, reference: null, collectedAt: "2026-12-02T15:00:00Z" }] },
        { kind: "TASK", id: "task-1", label: "F001-000456", customerName: "Rosa Quispe", currency: "PEN", amount: 240,
          collectedHere: 200, remaining: 40, deliveryResult: null,
          collections: [{ method: "YAPE_PLIN", amount: 50, reference: "OP-9", collectedAt: "2026-12-02T15:10:00Z" }] },
      ],
    }],
  }],
};

let fetchMock: ReturnType<typeof vi.fn>;

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <PortalOfflineProvider userId="u-1" store={createMemoryStore()} send={() => Promise.resolve()}>
        <MemoryRouter><PortalCashSummaryPage /></MemoryRouter>
      </PortalOfflineProvider>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  emulatePhoneViewport(390);
  fetchMock = vi.fn(async () => new Response(JSON.stringify(SUMMARY), {
    status: 200, headers: { "content-type": "application/json" },
  }));
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("«Mi caja»", () => {
  it("pide el día de hoy y pinta lo cobrado por medio, lo que hay que rendir y su estado", async () => {
    renderPage();
    const total = await screen.findByRole("region", { name: "Total en PEN" });
    const url = new URL(String(fetchMock.mock.calls[0][0]));
    expect(url.pathname).toMatch(/\/portal\/cash-summary$/);
    expect(url.searchParams.get("date")).toBe(localToday());

    expect(within(total).getByText(money(350))).toBeInTheDocument();
    expect(within(total).getByText("Efectivo")).toBeInTheDocument();
    expect(within(total).getByText("Yape/Plin")).toBeInTheDocument();
    expect(within(total).queryByText("Cheque")).not.toBeInTheDocument();
    expect(within(total).getByText("Pendiente de rendir")).toBeInTheDocument();
    expect(within(total).getByText(money(100))).toBeInTheDocument();

    const trip = screen.getByRole("region", { name: "Viaje SH-00000042" });
    expect(within(trip).getByText("Contado, por confirmar")).toBeInTheDocument();
    expect(within(trip).getByText("Cobro · F001-000456")).toBeInTheDocument();
    expect(within(trip).getByText(`Falta ${money(40)}`)).toBeInTheDocument();
    expect(screen.getByText(/no mueve dinero/)).toBeInTheDocument();
  });

  it("otro día se pide con su fecha", async () => {
    renderPage();
    await screen.findByRole("region", { name: "Total en PEN" });
    fireEvent.change(screen.getByLabelText("Día"), { target: { value: "2026-11-30" } });
    await waitFor(() => expect(fetchMock.mock.calls.some(([input]) =>
      new URL(String(input)).searchParams.get("date") === "2026-11-30")).toBe(true));
  });

  it("un día sin cobros lo dice", async () => {
    fetchMock.mockImplementation(async () => new Response(JSON.stringify({ date: "2026-12-02", scope: "DRIVER", totals: [], trips: [] }), {
      status: 200, headers: { "content-type": "application/json" },
    }));
    renderPage();
    expect(await screen.findByText("Nada que cobrar este día")).toBeInTheDocument();
  });

  it("localToday usa el calendario del teléfono", () => {
    expect(localToday(new Date(2026, 0, 5, 23, 59))).toBe("2026-01-05");
  });
});
