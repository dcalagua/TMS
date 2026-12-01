import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { TrackingWidgetView } from "../../shared/api/trackingWidgetApi";

/**
 * Configuración › «Widget de seguimiento» (V86): crearlo, los sitios permitidos con la misma regla que el
 * servidor, el fragmento para pegar, la clave nueva tras confirmar, y la vista de solo lectura.
 */

let capabilities: string[] = [];
vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "DEMO", name: "Demo" },
    hasCapability: (capability: string) => capabilities.includes(capability),
    hasPermission: () => false,
  }),
}));

const confirmDialog = vi.fn(async () => true);
vi.mock("../../lib/ui", () => ({
  confirmDialog: (...args: unknown[]) => confirmDialog(...(args as [])),
  notifySuccess: vi.fn(),
  notifyError: vi.fn(),
}));

import { normalizeOrigin } from "../../shared/api/trackingWidgetApi";
import { TrackingWidgetSettingsPage } from "./TrackingWidgetSettingsPage";
import { axe } from "../../a11y/axe";

const KEY = "wk_AbCdEfGhIjKlMnOpQrStUvWx";
const UNCONFIGURED: TrackingWidgetView = {
  configured: false, enabled: false, widgetKey: null, allowedOrigins: [], themeColor: "#1565C0", version: null, updatedAt: null,
};
const CONFIGURED: TrackingWidgetView = {
  configured: true, enabled: true, widgetKey: KEY, allowedOrigins: ["https://shop.example.pe"], themeColor: "#0A7D3B",
  version: 0, updatedAt: "2026-11-30T15:00:00Z",
};

let current: TrackingWidgetView;
let fetchMock: ReturnType<typeof vi.fn>;

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={["/settings/tracking-widget"]}>
        <TrackingWidgetSettingsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  capabilities = ["CUSTOMER_NOTIFICATIONS_VIEW", "CUSTOMER_NOTIFICATIONS_MANAGE"];
  current = UNCONFIGURED;
  confirmDialog.mockClear();
  fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
    if (String(url).endsWith("/tracking-widget/rotate-key")) {
      current = { ...current, widgetKey: "wk_ZyXwVuTsRqPoNmLkJiHgFeDc", version: (current.version ?? 0) + 1 };
      return json(current);
    }
    if (init?.method === "PUT") {
      const body = JSON.parse(String(init.body));
      current = { ...CONFIGURED, ...body, configured: true, widgetKey: KEY, version: 0 };
      return json(current);
    }
    return json(current);
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("TrackingWidgetSettingsPage", () => {
  it("creates the widget with the sites the server would accept, then shows the snippet", async () => {
    renderPage();
    expect(await screen.findByText("Guarda el widget una vez para obtener su clave y el fragmento.")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("switch"));
    const site = screen.getByRole("textbox", { name: "Agregar sitio" });
    fireEvent.change(site, { target: { value: "http://shop.example.pe" } });
    expect(screen.getByText("Usa https://dominio (http solo para localhost), sin ruta ni *.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Agregar" })).toBeDisabled();

    fireEvent.change(site, { target: { value: "https://Shop.Example.pe/" } });
    fireEvent.click(screen.getByRole("button", { name: "Agregar" }));
    expect(within(screen.getByRole("list", { name: "Sitios permitidos" })).getByText("https://shop.example.pe")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Crear widget" }));
    await waitFor(() => expect(screen.getByTestId("widget-snippet")).toHaveTextContent(
      `<script src="${window.location.origin}/widget.js" data-key="${KEY}" data-color="#1565C0" async></script>`));

    const put = fetchMock.mock.calls.find(([, init]) => (init as RequestInit | undefined)?.method === "PUT") as [string, RequestInit];
    expect(put[0]).toMatch(/\/tracking-widget$/);
    expect(new Headers(put[1].headers).get("X-Company-Id")).toBe("company-1");
    expect(JSON.parse(String(put[1].body))).toEqual({
      enabled: true, allowedOrigins: ["https://shop.example.pe"], themeColor: "#1565C0", version: null,
    });
  });

  it("asks before giving the widget a new key", async () => {
    current = CONFIGURED;
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Generar clave nueva" }));
    await waitFor(() => expect(confirmDialog).toHaveBeenCalledTimes(1));
    await waitFor(() => expect(screen.getByTestId("widget-snippet")).toHaveTextContent("wk_ZyXwVuTsRqPoNmLkJiHgFeDc"));
    expect(fetchMock.mock.calls.some(([url]) => String(url).endsWith("/tracking-widget/rotate-key"))).toBe(true);
  });

  it("is read-only for someone who can only view, and closed to someone without the capability", async () => {
    capabilities = ["CUSTOMER_NOTIFICATIONS_VIEW"];
    current = CONFIGURED;
    const view = renderPage();
    expect(await screen.findByText("Puedes ver el widget, pero no cambiarlo.")).toBeInTheDocument();
    expect(screen.getByRole("switch")).toBeDisabled();
    expect(screen.queryByRole("button", { name: "Guardar" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Generar clave nueva" })).not.toBeInTheDocument();
    view.unmount();

    capabilities = [];
    renderPage();
    expect(screen.getByText("Sin acceso al widget de seguimiento")).toBeInTheDocument();
  });

  it("normalises origins like the server: https, http only for localhost, no path, no wildcard", () => {
    expect(normalizeOrigin("https://Shop.Example.pe/")).toBe("https://shop.example.pe");
    expect(normalizeOrigin("http://localhost:3000")).toBe("http://localhost:3000");
    expect(normalizeOrigin("http://shop.example.pe")).toBeNull();
    expect(normalizeOrigin("https://*.example.pe")).toBeNull();
    expect(normalizeOrigin("https://shop.example.pe/tienda")).toBeNull();
  });
});

// E3: barrida de accesibilidad de las pantallas nuevas. axe cubre una parte de la WCAG (nombres,
// etiquetas, roles, ARIA); el contraste y el orden de foco se miran en el navegador.
describe("accesibilidad (axe)", () => {
  it("no tiene violaciones detectables con los datos cargados", async () => {
    const { container } = renderPage();
    await screen.findByText("Guarda el widget una vez para obtener su clave y el fragmento.");
    expect(await axe(container)).toHaveNoViolations();
  });
});
