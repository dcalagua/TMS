import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { InsertionOption, InsertionOptionsView } from "../../../shared/api/dynamicPlanningApi";
import type { SequencePlan } from "../../../shared/api/routeOptimizationApi";
import { UrgentInsertionDrawer } from "./UrgentInsertionDrawer";

/**
 * «Insertar como urgente» (ADR-037). Lo que se protege: las opciones con sus cifras en el orden del
 * backend, que un camión en ruta no se puede elegir sin confirmar que la mercancía va a bordo, que un
 * viaje bloqueado no se aplica, y que aplicar pasa por `confirmDialog` con viaje, versión y posición.
 */

const confirmDialog = vi.fn(async () => true);
vi.mock("../../../lib/ui", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../../lib/ui")>()),
  confirmDialog: (...args: unknown[]) => confirmDialog(...(args as [])),
  notifySuccess: vi.fn(),
  notifyError: vi.fn(),
}));

function plan(ids: string[]): SequencePlan {
  return {
    destinationIds: ids, distanceKm: 10, drivingMinutes: 10, totalMinutes: 30, windowViolations: 0, unscheduledStops: 0,
    stops: ids.map((id, index) => ({
      sequence: index + 1, destinationId: id, code: id, name: `Cliente ${id}`, latitude: -12.1, longitude: -77.0,
      windowStart: null, windowEnd: null, legKm: 5, legMinutes: 5, etaArrivalAt: null, etaDepartureAt: null,
      waitMinutes: 0, missesWindow: false,
    })),
  };
}

function option(overrides: Partial<InsertionOption>): InsertionOption {
  return {
    rank: 1, tripId: "trip-road", shipmentNumber: "SH-00000101", tripStatus: "IN_TRANSIT", tripVersion: 4,
    vehiclePlate: "ABC-123", carrierName: "Transportes Andinos", onRoad: true, feasible: true, blockedReason: null,
    requiresGoodsOnBoard: true, position: 3, insertAfter: "Cliente Medio", joinsExistingStop: false,
    addedKm: 2.4, addedMinutes: 14, newEtaArrivalAt: "2026-11-30T16:20:00Z", newStopMissesWindow: false,
    windowsAtRiskBefore: 0, windowsAtRiskAfter: 0, capacityBinding: "WEIGHT", capacityUsedPercentAfter: 62,
    truckDistanceKm: 3.1,
    truck: { source: "LIVE_POSITION", latitude: -12.12, longitude: -77.0, label: null, at: "2026-11-30T15:00:00Z", positionRecordedAt: "2026-11-30T14:58:00Z" },
    provenance: "ESTIMATE", before: plan(["m"]), after: plan(["m", "u"]),
    ...overrides,
  };
}

const VIEW: InsertionOptionsView = {
  orderId: "order-1", orderNumber: "TO-00000777", customerName: "Ferretería Sur", priority: "URGENT",
  serviceDate: "2026-11-30", destination: { id: "u", code: "SUR", name: "Ferretería Sur", latitude: -12.13, longitude: -77.0 },
  windowStart: "14:00:00", windowEnd: "18:00:00", weightKg: 120, volumeM3: 1, pallets: 1,
  eligible: true, notEligibleReason: null, tripsConsidered: 3, tripsMeasured: 3,
  options: [
    option({}),
    option({
      rank: 2, tripId: "trip-confirmed", shipmentNumber: "SH-00000102", tripStatus: "CONFIRMED", tripVersion: 2,
      onRoad: false, requiresGoodsOnBoard: false, position: 2, addedKm: 6.8, addedMinutes: 22, truckDistanceKm: 9.5,
      truck: { source: "PLANNED_DEPARTURE", latitude: -12.0, longitude: -77.0, label: "CD Lima", at: "2026-11-30T16:00:00Z", positionRecordedAt: null },
    }),
    option({
      rank: 3, tripId: "trip-full", shipmentNumber: "SH-00000103", tripStatus: "CONFIRMED", onRoad: false,
      requiresGoodsOnBoard: false, feasible: false, blockedReason: "CAPACITY", capacityUsedPercentAfter: 118,
    }),
  ],
};

let view: InsertionOptionsView = VIEW;
const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
  const url = String(input);
  if (url.endsWith("/insertion-options/apply")) {
    return new Response(JSON.stringify({ trip: { id: "trip-road" }, stops: [] }), {
      status: 200, headers: { "content-type": "application/json" },
    });
  }
  return new Response(JSON.stringify(view), { status: 200, headers: { "content-type": "application/json" } });
});

beforeEach(() => {
  view = VIEW;
  confirmDialog.mockClear();
  fetchMock.mockClear();
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
});

function renderDrawer(canApply = true) {
  const onApplied = vi.fn();
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  render(
    <QueryClientProvider client={queryClient}>
      <UrgentInsertionDrawer companyId="company-1" orderId="order-1" orderNumber="TO-00000777" canApply={canApply}
        onClose={vi.fn()} onApplied={onApplied} />
    </QueryClientProvider>,
  );
  return { onApplied };
}

function appliedBody() {
  const call = fetchMock.mock.calls.find(([url]) => String(url).endsWith("/insertion-options/apply"));
  return JSON.parse(String((call as unknown as [string, RequestInit])[1].body));
}

describe("el drawer de insertar como urgente", () => {
  it("lista los viajes con +km, +min, hora nueva, capacidad y distancia del camión", async () => {
    renderDrawer();

    const list = await screen.findByRole("list", { name: "Opciones de inserción" });
    const rows = within(list).getAllByRole("listitem");
    expect(rows).toHaveLength(3);
    expect(within(rows[0]).getByText("1. SH-00000101")).toBeInTheDocument();
    expect(within(rows[0]).getByText("+2,4 km")).toBeInTheDocument();
    expect(within(rows[0]).getByText("Solo con mercancía a bordo")).toBeInTheDocument();
    expect(within(rows[0]).getByText("62 %")).toBeInTheDocument();
    expect(within(rows[0]).getByText("3,1 km")).toBeInTheDocument();
    expect(within(rows[2]).getByText("No cabe")).toBeInTheDocument();
    expect(screen.getByRole("application", { name: "Mapa de recorrido actual y propuesto" })).toBeInTheDocument();
  });

  it("un camión en ruta solo se aplica tras confirmar que la mercancía va a bordo", async () => {
    const { onApplied } = renderDrawer();
    const insert = await screen.findByRole("button", { name: "Insertar en SH-00000101" });
    expect(insert).toBeDisabled();

    await userEvent.click(screen.getByLabelText("La mercancía de este pedido ya va en el camión"));
    expect(insert).toBeEnabled();
    await userEvent.click(insert);

    expect(confirmDialog).toHaveBeenCalledTimes(1);
    await waitFor(() => expect(onApplied).toHaveBeenCalled());
    expect(appliedBody()).toEqual({ tripId: "trip-road", version: 4, position: 3, goodsOnBoard: true });
  });

  it("un viaje que no ha salido se inserta sin la casilla", async () => {
    const { onApplied } = renderDrawer();
    await userEvent.click(await screen.findByRole("listitem", { name: "Viaje SH-00000102" }));
    const insert = screen.getByRole("button", { name: "Insertar en SH-00000102" });
    expect(screen.queryByLabelText("La mercancía de este pedido ya va en el camión")).not.toBeInTheDocument();

    await userEvent.click(insert);

    await waitFor(() => expect(onApplied).toHaveBeenCalled());
    expect(appliedBody()).toEqual({ tripId: "trip-confirmed", version: 2, position: 2, goodsOnBoard: false });
  });

  it("un viaje bloqueado no se puede aplicar", async () => {
    renderDrawer();
    await userEvent.click(await screen.findByRole("listitem", { name: "Viaje SH-00000103" }));

    expect(screen.getByRole("button", { name: "Insertar en SH-00000103" })).toBeDisabled();
  });

  it("un pedido que no es de hoy lo dice y no ofrece nada", async () => {
    view = { ...VIEW, eligible: false, notEligibleReason: "NOT_TODAY", options: [] };
    renderDrawer();

    expect(await screen.findByText("El pedido no es para hoy: «Insertar como urgente» trabaja con los viajes del día.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Insertar" })).toBeDisabled();
  });
});
