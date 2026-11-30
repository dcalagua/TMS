import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { createMemoryStore } from "./offline/memoryStore";
import { PortalOfflineProvider } from "./offline/PortalOfflineProvider";
import type { OutboxEntry } from "./offline/types";
import { PositionSharingCard, PositionSharingChip, PositionSharingProvider } from "./PositionSharing";

/**
 * «Compartiendo ubicación» (ADR-033): se activa a la vista, deja un indicador con pausa, manda la
 * ubicación por la cola con su `Idempotency-Key`, deja de mirar el GPS al pausar, y fuera de ruta no
 * ofrece nada.
 */

const TRIP = { tripId: "t-1", companyId: "c-1", shipmentNumber: "SH-1" };

function fakeGeolocation() {
  let success: PositionCallback | null = null;
  const geo = {
    watchPosition: vi.fn((onSuccess: PositionCallback) => { success = onSuccess; return 7; }),
    clearWatch: vi.fn(),
    getCurrentPosition: vi.fn(),
    emit(latitude: number, longitude: number, timestamp: number) {
      success?.({
        timestamp,
        coords: { latitude, longitude, accuracy: 8, speed: 10, heading: 90, altitude: null, altitudeAccuracy: null },
      } as unknown as GeolocationPosition);
    },
  };
  return geo;
}

function renderSharing(geo: ReturnType<typeof fakeGeolocation>, send: (entry: OutboxEntry) => Promise<unknown>, onTheRoad = true) {
  return render(
    <QueryClientProvider client={new QueryClient()}>
      <PortalOfflineProvider userId="u-1" store={createMemoryStore()} send={send}>
        <PositionSharingProvider geolocation={geo as unknown as Geolocation}>
          <PositionSharingChip />
          <PositionSharingCard trip={TRIP} onTheRoad={onTheRoad} />
        </PositionSharingProvider>
      </PortalOfflineProvider>
    </QueryClientProvider>,
  );
}

afterEach(() => {
  try { localStorage.clear(); } catch { /* sin almacenamiento */ }
});

describe("PositionSharing", () => {
  it("se activa a la vista, manda la ubicación por la cola y se pausa", async () => {
    const user = userEvent.setup();
    const geo = fakeGeolocation();
    const send = vi.fn(async () => ({ recorded: 1, skipped: 0, refused: 0 }));
    renderSharing(geo, send);

    expect(geo.watchPosition).not.toHaveBeenCalled();
    await user.click(screen.getByRole("button", { name: "Activar" }));
    await waitFor(() => expect(geo.watchPosition).toHaveBeenCalledTimes(1));
    expect(screen.getByRole("button", { name: "Compartiendo ubicación" })).toBeInTheDocument();

    await act(async () => { geo.emit(-12.05, -77.04, Date.now()); });
    await waitFor(() => expect(send).toHaveBeenCalledTimes(1));
    const sent = (send.mock.calls[0] as unknown as [OutboxEntry])[0];
    expect(sent).toMatchObject({ kind: "POSITION", tripId: "t-1", latitude: -12.05, longitude: -77.04, speedKph: 36 });
    expect(sent.idempotencyKey).toBeTruthy();

    // Dentro del minuto, otra lectura no sale.
    await act(async () => { geo.emit(-12.06, -77.04, Date.now() + 5_000); });
    expect(send).toHaveBeenCalledTimes(1);

    await user.click(screen.getByRole("button", { name: "Pausar" }));
    expect(geo.clearWatch).toHaveBeenCalledWith(7);
    expect(screen.getByRole("button", { name: "Ubicación en pausa" })).toBeInTheDocument();
  });

  it("fuera de ruta no ofrece compartir ni enciende el GPS", () => {
    const geo = fakeGeolocation();
    renderSharing(geo, vi.fn(), false);
    expect(screen.queryByRole("button", { name: "Activar" })).not.toBeInTheDocument();
    expect(geo.watchPosition).not.toHaveBeenCalled();
  });
});
