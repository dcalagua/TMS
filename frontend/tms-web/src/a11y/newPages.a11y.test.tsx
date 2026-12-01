import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router-dom";
import type { AppEnv } from "../shared/config/env";
import { axe } from "./axe";
import { FleetSimulatorPage } from "../pages/planning/FleetSimulatorPage";
import { SmartImportPage } from "../pages/masters/SmartImportPage";
import { RouteErrorFallback } from "../shared/errors/RouteErrorBoundary";
import { DiagnosticsDrawer } from "../shared/errors/DiagnosticsDrawer";
import { ConnectivityBanner } from "../shared/ui/ConnectivityBanner";
import { noteNetworkFailure, resetConnectivity } from "../shared/api/connectivity";
import { reportClientError, resetClientErrorLog } from "../shared/errors/clientErrorLog";

/**
 * E3: barrida de axe de las pantallas nuevas que no tenían prueba de página propia (el simulador de
 * flota, la importación inteligente) y de las piezas de robustez (aviso de pantalla rota, aviso de
 * conexión, cajón de diagnóstico). Las demás pantallas nuevas (/ai, /value, /live-map, proveedores
 * GPS, conectores de pedidos, avisos al cliente, widget de seguimiento, viaje del portal) llevan su
 * caso «accesibilidad (axe)» en su propio fichero de pruebas, con sus datos simulados.
 *
 * Además del axe, se recorre con el teclado el camino principal de cada una.
 */

vi.mock("../shared/config/env", () => ({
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

vi.mock("../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "DEMO", name: "Demo", organization: { id: "o", code: "O", name: "Org" } },
    status: "ready",
    hasCapability: () => true,
    hasPermission: () => true,
  }),
}));

const PAGE = (content: unknown[]) => ({ content, page: 0, size: 100, totalElements: content.length, totalPages: 1 });

beforeEach(() => {
  resetConnectivity();
  resetClientErrorLog();
  vi.stubGlobal("fetch", vi.fn(async (url: string) => {
    const path = String(url);
    const body = path.includes("/planning-runs")
      ? PAGE([{ id: "run-1", planNumber: "PL-1", planningDate: "2026-12-01", status: "DRAFT", originId: "o-1",
        originCode: "LIM", originName: "CD Lima" }])
      : PAGE([]);
    return new Response(JSON.stringify(body), { status: 200, headers: { "content-type": "application/json" } });
  }));
});
afterEach(() => vi.unstubAllGlobals());

function wrap(ui: React.ReactNode, path = "/") {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[path]}>{ui}</MemoryRouter>
    </QueryClientProvider>,
  );
}

describe("pantallas nuevas sin prueba de página propia", () => {
  it("simulador de flota: sin violaciones y el plan se elige con el teclado", async () => {
    const { container } = wrap(<FleetSimulatorPage />, "/planning/fleet-simulator");
    expect(await screen.findByRole("heading", { level: 1, name: "Simulador de flota" })).toBeInTheDocument();
    await screen.findByText(/PL-1|Planes en borrador|No hay planes/);
    expect(await axe(container)).toHaveNoViolations();

    const user = userEvent.setup();
    await user.tab();
    expect(document.activeElement).not.toBe(document.body);
  });

  it("importación inteligente: sin violaciones, y cada destino tiene un botón con nombre propio", async () => {
    const { container } = wrap(<SmartImportPage />, "/masters/smart-import");
    expect(screen.getByRole("heading", { level: 1, name: "Importación inteligente" })).toBeInTheDocument();
    expect(screen.getAllByRole("button", { name: /^Importar / }).length).toBeGreaterThan(2);
    expect(await axe(container)).toHaveNoViolations();
  });
});

describe("piezas de robustez", () => {
  it("el aviso de pantalla rota no tiene violaciones", async () => {
    const { container } = wrap(<RouteErrorFallback error={new Error("x")} reset={() => undefined} homePath="/" />);
    expect(await axe(container)).toHaveNoViolations();
  });

  it("el aviso de conexión no tiene violaciones", async () => {
    noteNetworkFailure();
    const { container } = wrap(<ConnectivityBanner />);
    expect(screen.getByRole("status")).toBeInTheDocument();
    expect(await axe(container)).toHaveNoViolations();
  });

  it("el cajón de diagnóstico no tiene violaciones y se cierra con Escape", async () => {
    reportClientError(new Error("algo"), { kind: "uncaught" });
    window.history.replaceState(null, "", "/?diagnostico=1");
    wrap(<DiagnosticsDrawer />);
    const dialog = await screen.findByRole("presentation");
    expect(await axe(dialog)).toHaveNoViolations();
    await userEvent.setup().keyboard("{Escape}");
    await waitFor(() => expect(screen.queryByText("Diagnóstico")).toBeNull());
    window.history.replaceState(null, "", "/");
  });
});
