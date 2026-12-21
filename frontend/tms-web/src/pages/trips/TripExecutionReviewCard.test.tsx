import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { TripExecutionReview } from "../../shared/api/executionReviewApi";

/**
 * La tarjeta «Retroalimentación» del viaje. Lo que se protege: la calidad del GPS se dice en palabras,
 * cada hallazgo lleva su nombre y su frase, una revisión provisional lo avisa, «Recalcular» pide el
 * POST y reemplaza lo mostrado, y quien no puede ejecutar el viaje no ve el botón.
 */

const notifySuccess = vi.fn();
const notifyError = vi.fn();
vi.mock("../../lib/ui", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/ui")>()),
  notifySuccess: (...args: unknown[]) => notifySuccess(...args),
  notifyError: (...args: unknown[]) => notifyError(...args),
}));

import { TripExecutionReviewCard } from "./TripExecutionReviewCard";

function review(overrides: Partial<TripExecutionReview> = {}): TripExecutionReview {
  return {
    tripId: "t-1", shipmentNumber: "SH-00000501", tripStatus: "IN_TRANSIT", provisional: true,
    analyzedAt: "2026-12-01T15:00:00Z",
    gps: { quality: "PARTIAL", positionCount: 140, coveragePct: 62, largestGapMinutes: 48 },
    plannedKm: 80, drivenKm: 91,
    findings: [
      {
        id: null, type: "SLOW_MOVEMENT", severity: "INFO", stopId: null, stopSequence: null, locationId: null,
        locationName: null, startedAt: "2026-12-01T13:10:00Z", endedAt: "2026-12-01T13:40:00Z", durationMinutes: 30,
        latitude: -12.04, longitude: -77.03, distanceM: null, expectedMinutes: null, actualMinutes: null,
        detail: { averageSpeedKph: 6.4 },
      },
      {
        id: null, type: "CUSTOMER_WAIT", severity: "WARNING", stopId: "s-1", stopSequence: 1, locationId: "l-1",
        locationName: "Bodega San Martín", startedAt: "2026-12-01T14:00:00Z", endedAt: "2026-12-01T14:50:00Z",
        durationMinutes: 50, latitude: null, longitude: null, distanceM: null, expectedMinutes: 15, actualMinutes: 50,
        detail: {},
      },
    ],
    ...overrides,
  };
}

function json(body: unknown) {
  return new Response(JSON.stringify(body), { status: 200, headers: { "content-type": "application/json" } });
}

let current = review();
let fetchMock: ReturnType<typeof vi.fn>;

function renderCard(canRecompute = true) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <TripExecutionReviewCard companyId="company-1" tripId="t-1" canRecompute={canRecompute}
        origin={{ latitude: -12.0, longitude: -77.1, label: "CD Lima" }}
        stops={[{ id: "l-1", sequence: 1, latitude: -12.05, longitude: -77.04, label: "Bodega San Martín" }]}
        track={[{ latitude: -12.0, longitude: -77.1 }, { latitude: -12.04, longitude: -77.03 }]} />
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  current = review();
  notifySuccess.mockClear();
  notifyError.mockClear();
  fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = String(input);
    if (url.endsWith("/execution-review/recompute") && init?.method === "POST") {
      return json(review({
        provisional: false, analyzedAt: "2026-12-01T20:00:00Z", tripStatus: "COMPLETED",
        gps: { quality: "COMPLETE", positionCount: 300, coveragePct: 96, largestGapMinutes: 4 }, findings: [],
      }));
    }
    return json(current);
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("TripExecutionReviewCard", () => {
  it("dice la calidad del GPS y lista los hallazgos con su nombre y su frase", async () => {
    renderCard();
    expect(await screen.findByText("GPS parcial: hallazgos incompletos")).toBeInTheDocument();
    expect(screen.getByText("Provisional")).toBeInTheDocument();
    const list = screen.getByRole("list", { name: "Hallazgos del viaje" });
    expect(within(list).getByText("Tránsito lento (congestión probable)")).toBeInTheDocument();
    expect(within(list).getByText(/velocidad media 6,4 km\/h|velocidad media 6.4 km\/h/)).toBeInTheDocument();
    expect(within(list).getByText("Espera en el cliente")).toBeInTheDocument();
    expect(within(list).getByText(/50 min contra 15 min previstos/)).toBeInTheDocument();
    expect(within(list).getByText(/Parada 1 · Bodega San Martín/)).toBeInTheDocument();
  });

  it("«Recalcular» guarda la revisión y muestra el resultado nuevo", async () => {
    renderCard();
    await screen.findByText("GPS parcial: hallazgos incompletos");
    fireEvent.click(screen.getByRole("button", { name: /Recalcular/ }));
    expect(await screen.findByText("GPS completo")).toBeInTheDocument();
    expect(screen.getByText("Sin hallazgos: el viaje se ejecutó como se planificó.")).toBeInTheDocument();
    expect(screen.queryByText("Provisional")).not.toBeInTheDocument();
    await waitFor(() => expect(notifySuccess).toHaveBeenCalledWith("Retroalimentación recalculada"));
    expect(fetchMock.mock.calls.some(([u, init]) => String(u).endsWith("/recompute") && init?.method === "POST")).toBe(true);
  });

  it("sin permiso de ejecución no ofrece «Recalcular»", async () => {
    renderCard(false);
    await screen.findByText("GPS parcial: hallazgos incompletos");
    expect(screen.queryByRole("button", { name: /Recalcular/ })).not.toBeInTheDocument();
  });

  it("sin GPS lo dice: solo se revisan los horarios", async () => {
    current = review({ gps: { quality: "NONE", positionCount: 0, coveragePct: null, largestGapMinutes: null }, findings: [] });
    renderCard();
    expect(await screen.findByText("Sin GPS: solo hallazgos por horarios")).toBeInTheDocument();
    expect(screen.getByText(/Sin GPS no se pueden revisar detenciones ni tránsito/)).toBeInTheDocument();
  });

  it("muestra el mapa a pedido", async () => {
    renderCard();
    await screen.findByText("GPS parcial: hallazgos incompletos");
    fireEvent.click(screen.getByRole("button", { name: "Ver en el mapa" }));
    expect(await screen.findByRole("application", { name: "Mapa de la retroalimentación del viaje" })).toBeInTheDocument();
  });
});
