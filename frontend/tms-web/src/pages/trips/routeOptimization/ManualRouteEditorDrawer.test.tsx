import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { TripStopView } from "../../../shared/api/planningApi";
import { ManualRouteEditorDrawer } from "./ManualRouteEditorDrawer";
import { moveItem } from "./sequenceUtils";

/**
 * El editor manual de ruta (ADR-031). Lo que se protege: mover una parada pide al backend la
 * medición del orden nuevo (recalcula en vivo), y guardar manda ese orden como `MANUAL` con la
 * versión que devolvió la medición.
 */

vi.mock("../../../lib/ui", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../../lib/ui")>()),
  confirmDialog: vi.fn(async () => true),
  notifySuccess: vi.fn(),
  notifyError: vi.fn(),
}));

function stop(id: string, sequence: number): TripStopView {
  return { id: `s-${id}`, sequence, destinationId: id, destinationCode: id.toUpperCase(),
    destinationName: `Cliente ${id.toUpperCase()}` } as unknown as TripStopView;
}

const STOPS = [stop("a", 1), stop("b", 2), stop("c", 3)];

function viewFor(order: string[]) {
  const planOf = (ids: string[], km: number) => ({
    destinationIds: ids, distanceKm: km, drivingMinutes: 30, totalMinutes: 60, windowViolations: 0, unscheduledStops: 0,
    stops: ids.map((id, index) => ({ sequence: index + 1, destinationId: id, code: id, name: `Cliente ${id.toUpperCase()}`,
      latitude: null, longitude: null, windowStart: null, windowEnd: null, legKm: null, legMinutes: null,
      etaArrivalAt: null, etaDepartureAt: null, waitMinutes: 0, missesWindow: false })),
  });
  return {
    tripId: "trip-1", shipmentNumber: "SH-1", tripVersion: 3, tripStatus: "DRAFT", applicable: true,
    notApplicableReason: null, algorithm: "MANUAL", provenance: "ESTIMATE", provider: null,
    departureAt: "2026-12-01T11:00:00Z", departureAssumed: false, origin: null,
    current: planOf(["a", "b", "c"], 30), proposed: planOf(order, 25), savingsKm: 5, savingsPercent: 16.7,
    savingsMinutes: 0, improved: true, unlocatedStops: 0, lastChange: null,
  };
}

const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
  const body = init?.body ? JSON.parse(String(init.body)) : {};
  const payload = String(input).endsWith("/apply") ? { trip: { id: "trip-1" }, stops: [] } : viewFor(body.destinationIds);
  return new Response(JSON.stringify(payload), { status: 200, headers: { "content-type": "application/json" } });
});

beforeEach(() => {
  fetchMock.mockClear();
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
});

function previewBodies(): string[][] {
  return fetchMock.mock.calls
    .filter(([url]) => String(url).endsWith("/sequence-optimization/preview"))
    .map(([, init]) => JSON.parse(String(init?.body)).destinationIds);
}

describe("moveItem", () => {
  it("mueve un elemento sin tocar el arreglo original", () => {
    const items = ["a", "b", "c", "d"];
    expect(moveItem(items, 3, 0)).toEqual(["d", "a", "b", "c"]);
    expect(moveItem(items, 0, 2)).toEqual(["b", "c", "a", "d"]);
    expect(moveItem(items, 1, 9)).toBe(items);
    expect(items).toEqual(["a", "b", "c", "d"]);
  });
});

describe("el editor manual de ruta", () => {
  it("recalcula al mover una parada y guarda el orden como MANUAL", async () => {
    const onSaved = vi.fn();
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
    render(
      <QueryClientProvider client={queryClient}>
        <ManualRouteEditorDrawer companyId="company-1" tripId="trip-1" stops={STOPS} canSave
          onClose={vi.fn()} onSaved={onSaved} />
      </QueryClientProvider>,
    );

    await waitFor(() => expect(previewBodies()).toContainEqual(["a", "b", "c"]));
    const save = screen.getByRole("button", { name: "Guardar" });
    expect(save).toBeDisabled();

    await userEvent.click(screen.getByRole("button", { name: "Bajar Cliente A" }));

    await waitFor(() => expect(previewBodies()).toContainEqual(["b", "a", "c"]));
    await waitFor(() => expect(screen.getByRole("button", { name: "Guardar" })).toBeEnabled());
    await userEvent.click(screen.getByRole("button", { name: "Guardar" }));

    await waitFor(() => expect(onSaved).toHaveBeenCalled());
    const applyCall = fetchMock.mock.calls.find(([url]) => String(url).endsWith("/apply"));
    expect(JSON.parse(String(applyCall?.[1]?.body))).toEqual({
      destinationIds: ["b", "a", "c"], version: 3, source: "MANUAL",
    });
  });
});
