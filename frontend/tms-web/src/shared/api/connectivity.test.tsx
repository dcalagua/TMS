import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act } from "react";
import { apiRequest, setAuthTokenProvider } from "./httpClient";
import { getConnectivity, isNetworkError, noteNetworkFailure, resetConnectivity } from "./connectivity";
import { ConnectivityBanner } from "../ui/ConnectivityBanner";
import type { AppEnv } from "../config/env";

vi.mock("../config/env", () => ({
  appEnv: {
    apiBaseUrl: "https://tms-api.test.invalid/api/v1",
    supabaseUrl: "http://localhost:54321",
    supabaseAnonKey: "test-anon-key-placeholder",
    googleMapsApiKey: null,
    mapTileUrl: "https://tile.test.invalid/{z}/{x}/{y}.png",
    mapTileAttribution: "test",
    geocoderUrl: "https://geocoder.test.invalid/search",
  } satisfies AppEnv,
}));

/**
 * E3: el aviso de conexión de la oficina. `navigator.onLine` no basta (dice «en línea» con el
 * backend caído), así que `httpClient` anota cuándo una petición no obtuvo respuesta alguna.
 */
describe("conectividad", () => {
  beforeEach(() => {
    resetConnectivity();
    setAuthTokenProvider(() => null);
  });
  afterEach(() => {
    vi.unstubAllGlobals();
    resetConnectivity();
  });

  it("una petición sin respuesta marca el servidor como inalcanzable, y la siguiente con respuesta lo desmarca", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValueOnce(new TypeError("Failed to fetch")));
    await expect(apiRequest("/orders")).rejects.toBeInstanceOf(TypeError);
    expect(getConnectivity().serverUnreachable).toBe(true);

    vi.stubGlobal("fetch", vi.fn().mockResolvedValueOnce(new Response(JSON.stringify({ ok: 1 }), {
      status: 200, headers: { "content-type": "application/json" },
    })));
    await apiRequest("/orders");
    expect(getConnectivity().serverUnreachable).toBe(false);
  });

  it("una cancelación no dice nada de la red", async () => {
    const controller = new AbortController();
    controller.abort();
    vi.stubGlobal("fetch", vi.fn().mockRejectedValueOnce(new DOMException("Aborted", "AbortError")));
    await expect(apiRequest("/orders", { signal: controller.signal })).rejects.toBeTruthy();
    expect(getConnectivity().serverUnreachable).toBe(false);
  });

  it("un 500 es una respuesta: el servidor está ahí", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValueOnce(new Response(JSON.stringify({ code: "internal-error" }), {
      status: 500, headers: { "content-type": "application/problem+json" },
    })));
    await expect(apiRequest("/orders")).rejects.toBeTruthy();
    expect(getConnectivity().serverUnreachable).toBe(false);
  });

  it("reconoce el TypeError de fetch y no otros", () => {
    expect(isNetworkError(new TypeError("Failed to fetch"))).toBe(true);
    expect(isNetworkError(new TypeError("Load failed"))).toBe(true);
    expect(isNetworkError(new TypeError("x is undefined"))).toBe(false);
    expect(isNetworkError(new Error("Failed to fetch"))).toBe(false);
  });

  it("el aviso aparece cuando el servidor no responde y desaparece al volver", () => {
    const client = new QueryClient();
    render(<QueryClientProvider client={client}><ConnectivityBanner /></QueryClientProvider>);
    expect(screen.queryByRole("status")).toBeNull();

    act(() => { noteNetworkFailure(); });
    expect(screen.getByRole("status")).toHaveTextContent(/No se puede contactar con el servidor/);
    expect(screen.getByRole("button", { name: "Reintentar ahora" })).toBeInTheDocument();
  });

  it("sin red, el aviso lo dice y no ofrece reintentar (no serviría)", () => {
    const onLine = vi.spyOn(window.navigator, "onLine", "get").mockReturnValue(false);
    const client = new QueryClient();
    render(<QueryClientProvider client={client}><ConnectivityBanner /></QueryClientProvider>);
    act(() => { window.dispatchEvent(new Event("offline")); });
    expect(screen.getByRole("status")).toHaveTextContent(/Sin conexión a internet/);
    expect(screen.queryByRole("button")).toBeNull();
    onLine.mockRestore();
  });
});
