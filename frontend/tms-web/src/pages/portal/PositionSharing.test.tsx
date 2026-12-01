import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { createMemoryStore } from "./offline/memoryStore";
import { PortalOfflineProvider } from "./offline/PortalOfflineProvider";
import type { OutboxEntry } from "./offline/types";
import {
  PositionSharingCard, PositionSharingChip, PositionSharingProvider, ShareLocationBanner, type WakeLockApi,
} from "./PositionSharing";

/**
 * «Compartiendo ubicación» (ADR-033): se activa a la vista, deja un indicador con pausa, manda la
 * ubicación por la cola con su `Idempotency-Key`, deja de mirar el GPS al pausar, y fuera de ruta no
 * ofrece nada. Además: el banner de la lista insiste cuando el GPS del camión no reporta, y mientras
 * se comparte se pide que la pantalla no se apague.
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

function fakeWakeLock() {
  const release = vi.fn(async () => undefined);
  const api = { request: vi.fn(async () => ({ release })) };
  return { api: api as unknown as WakeLockApi & { request: typeof api.request }, release };
}

function renderSharing(geo: ReturnType<typeof fakeGeolocation>, send: (entry: OutboxEntry) => Promise<unknown>,
  onTheRoad = true, extra?: { wakeLock?: WakeLockApi | null; gpsReporting?: boolean; banner?: boolean }) {
  return render(
    <QueryClientProvider client={new QueryClient()}>
      <PortalOfflineProvider userId="u-1" store={createMemoryStore()} send={send}>
        <PositionSharingProvider geolocation={geo as unknown as Geolocation}
          wakeLock={extra?.wakeLock === undefined ? null : extra.wakeLock}>
          <PositionSharingChip />
          {extra?.banner && <ShareLocationBanner trip={TRIP} gpsReporting={extra.gpsReporting} />}
          <PositionSharingCard trip={TRIP} onTheRoad={onTheRoad} gpsReporting={extra?.gpsReporting} />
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
    await user.click(screen.getByRole("button", { name: "Compartir ubicación" }));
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
    expect(screen.queryByRole("button", { name: "Compartir ubicación" })).not.toBeInTheDocument();
    expect(geo.watchPosition).not.toHaveBeenCalled();
  });

  it("el banner insiste cuando el GPS del camión no reporta y empieza con un toque", async () => {
    const user = userEvent.setup();
    const geo = fakeGeolocation();
    renderSharing(geo, vi.fn(async () => ({ recorded: 1, skipped: 0, refused: 0 })), true,
      { gpsReporting: false, banner: true });

    expect(screen.getByText("Comparte tu ubicación · SH-1")).toBeInTheDocument();
    expect(screen.getByText("Este camión no está enviando GPS: comparte tu ubicación para que la torre te vea."))
      .toBeInTheDocument();
    expect(screen.getByText("La torre no recibe el GPS de este camión: comparte tu ubicación para que te vea."))
      .toBeInTheDocument();
    expect(geo.watchPosition).not.toHaveBeenCalled();

    await user.click(screen.getByRole("button", { name: "Compartir" }));
    await waitFor(() => expect(geo.watchPosition).toHaveBeenCalledTimes(1));
    // Compartiendo, el banner se retira.
    expect(screen.queryByText("Comparte tu ubicación · SH-1")).not.toBeInTheDocument();
  });

  it("con GPS reportando el banner no insiste", () => {
    renderSharing(fakeGeolocation(), vi.fn(), true, { gpsReporting: true, banner: true });
    expect(screen.getByText("Así la torre ve dónde vas y avisa a tus clientes la hora de llegada.")).toBeInTheDocument();
    expect(screen.queryByText(/no está enviando GPS/)).not.toBeInTheDocument();
  });

  it("mientras comparte pide la pantalla encendida y la suelta al pausar o al apagar el interruptor", async () => {
    const user = userEvent.setup();
    const geo = fakeGeolocation();
    const lock = fakeWakeLock();
    renderSharing(geo, vi.fn(async () => ({ recorded: 1, skipped: 0, refused: 0 })), true, { wakeLock: lock.api });

    expect(lock.api.request).not.toHaveBeenCalled();
    await user.click(screen.getByRole("button", { name: "Compartir ubicación" }));
    await waitFor(() => expect(lock.api.request).toHaveBeenCalledWith("screen"));
    const toggle = screen.getByRole("switch", { name: "Mantener la pantalla encendida" });
    expect(toggle).toBeChecked();

    await user.click(toggle);
    await waitFor(() => expect(lock.release).toHaveBeenCalledTimes(1));
    expect(toggle).not.toBeChecked();

    await user.click(toggle);
    await waitFor(() => expect(lock.api.request).toHaveBeenCalledTimes(2));
    await user.click(screen.getByRole("button", { name: "Pausar" }));
    await waitFor(() => expect(lock.release).toHaveBeenCalledTimes(2));
  });

  it("sin Wake Lock en el navegador no muestra el interruptor y sigue compartiendo", async () => {
    const user = userEvent.setup();
    const geo = fakeGeolocation();
    renderSharing(geo, vi.fn(async () => ({ recorded: 1, skipped: 0, refused: 0 })), true, { wakeLock: null });
    await user.click(screen.getByRole("button", { name: "Compartir ubicación" }));
    await waitFor(() => expect(geo.watchPosition).toHaveBeenCalledTimes(1));
    expect(screen.queryByRole("switch", { name: "Mantener la pantalla encendida" })).not.toBeInTheDocument();
    expect(screen.getByText(/Para compartir con el teléfono bloqueado, usa la app Android/)).toBeInTheDocument();
  });

  it("al volver de segundo plano avisa que la ubicación estuvo en pausa", async () => {
    const user = userEvent.setup();
    const geo = fakeGeolocation();
    renderSharing(geo, vi.fn(async () => ({ recorded: 1, skipped: 0, refused: 0 })));
    await user.click(screen.getByRole("button", { name: "Compartir ubicación" }));
    await waitFor(() => expect(geo.watchPosition).toHaveBeenCalledTimes(1));

    const visibility = vi.spyOn(document, "visibilityState", "get");
    visibility.mockReturnValue("hidden");
    act(() => { document.dispatchEvent(new Event("visibilitychange")); });
    visibility.mockReturnValue("visible");
    act(() => { document.dispatchEvent(new Event("visibilitychange")); });
    expect(await screen.findByText(/La ubicación se pausó mientras la app estaba en segundo plano/)).toBeInTheDocument();
    visibility.mockRestore();
  });
});
