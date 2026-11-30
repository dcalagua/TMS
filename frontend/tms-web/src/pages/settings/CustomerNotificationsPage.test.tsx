import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { CustomerNotificationPolicy, CustomerNotificationSettings } from "../../shared/api/customerNotificationsApi";

/**
 * «Avisos al cliente» (ADR-032): la tabla de los siete eventos, el chip del proveedor y el editor con
 * su vista previa. La red se sustituye por un `fetch` falso; la empresa, por su valor.
 */

let capabilities: string[] = [];
vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "DEMO", name: "Demo" },
    hasCapability: (capability: string) => capabilities.includes(capability),
    hasPermission: () => false,
  }),
}));

import { CustomerNotificationsPage } from "./CustomerNotificationsPage";

function policy(eventType: CustomerNotificationPolicy["eventType"], overrides: Partial<CustomerNotificationPolicy> = {}): CustomerNotificationPolicy {
  const body = "Hola {{cliente}}, tu pedido {{pedido}} salió. Llega {{eta}}. Síguelo: {{enlace}}";
  return {
    eventType, configured: false, enabled: false, channel: "WHATSAPP", recipientRule: "ORDER_THEN_DESTINATION",
    templateBody: body, defaultTemplateBody: body, templateKey: null, includeTrackingLink: true,
    etaThresholdMinutes: eventType === "ETA_UPDATED" ? 30 : null, version: null, updatedAt: null,
    ...overrides,
  };
}

const SETTINGS: CustomerNotificationSettings = {
  provider: "LOG",
  providerReady: true,
  dispatchEnabled: true,
  placeholders: [
    { key: "cliente", sample: "María" },
    { key: "pedido", sample: "SO-10045" },
    { key: "eta", sample: "hoy entre las 10:00 y las 11:00" },
    { key: "enlace", sample: "https://tms.example/t/Ab3" },
  ],
  policies: [
    policy("TRIP_DISPATCHED", { enabled: true, configured: true, version: 0, updatedAt: "2026-11-30T15:00:00Z" }),
    policy("ETA_UPDATED"), policy("DRIVER_NEARBY"), policy("DRIVER_ARRIVED"),
    policy("DELIVERED"), policy("PARTIALLY_DELIVERED"), policy("DELIVERY_FAILED"),
  ],
};

let fetchMock: ReturnType<typeof vi.fn>;

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={["/settings/customer-notifications"]}>
        <CustomerNotificationsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  capabilities = ["CUSTOMER_NOTIFICATIONS_VIEW", "CUSTOMER_NOTIFICATIONS_MANAGE"];
  fetchMock = vi.fn(async (url: string) => {
    if (String(url).includes("/customer-notifications/settings")) return json(SETTINGS);
    return json({ content: [], page: 0, size: 25, totalElements: 0 });
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("CustomerNotificationsPage", () => {
  it("lists the seven events with the demo-mode provider chip", async () => {
    renderPage();

    expect(await screen.findByText("Tu pedido salió")).toBeInTheDocument();
    for (const label of ["Nueva hora estimada", "El conductor está cerca", "El conductor llegó", "Pedido entregado",
      "Entrega parcial", "Entrega no realizada"]) {
      expect(screen.getByText(label)).toBeInTheDocument();
    }
    expect(screen.getByText("Modo demostración: los mensajes se registran sin enviarse")).toBeInTheDocument();
    expect(screen.getByRole("switch", { name: "Activar «Tu pedido salió»" })).toBeChecked();
    expect(screen.getByRole("switch", { name: "Activar «Entrega parcial»" })).not.toBeChecked();
    expect(screen.getAllByText("Texto sugerido")).toHaveLength(6);

    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toMatch(/\/customer-notifications\/settings$/);
    expect(new Headers(init.headers).get("X-Company-Id")).toBe("company-1");
  });

  it("opens the editor with a live preview that follows the text", async () => {
    renderPage();
    const editButtons = await screen.findAllByRole("button", { name: "Editar" });
    fireEvent.click(editButtons[0]);

    const preview = await screen.findByTestId("message-preview");
    expect(preview).toHaveTextContent("Hola María, tu pedido SO-10045 salió. Llega hoy entre las 10:00 y las 11:00.");

    const text = screen.getByRole("textbox", { name: "Texto del aviso" });
    fireEvent.change(text, { target: { value: "Hola {{cliente}}, total {{precio}}" } });
    expect(preview).toHaveTextContent("Hola María, total {{precio}}");
    expect(screen.getByText(/Marcadores que no existen: \{\{precio\}\}/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Guardar" })).toBeDisabled();

    fireEvent.click(screen.getByRole("button", { name: "Restaurar texto sugerido" }));
    expect(screen.getByRole("button", { name: "Guardar" })).toBeEnabled();
  });

  it("is read-only for someone who can only view", async () => {
    capabilities = ["CUSTOMER_NOTIFICATIONS_VIEW"];
    renderPage();

    expect(await screen.findByText("Puedes ver los avisos, pero no cambiarlos.")).toBeInTheDocument();
    expect(screen.getByRole("switch", { name: "Activar «Tu pedido salió»" })).toBeDisabled();
    const table = screen.getByRole("table");
    expect(within(table).queryAllByRole("button", { name: "Editar" })).toHaveLength(0);
    expect(within(table).getAllByRole("button", { name: "Ver" })).toHaveLength(7);
  });

  it("tells someone without the capability that they have no access", () => {
    capabilities = [];
    renderPage();
    expect(screen.getByText("Sin acceso a los avisos al cliente")).toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalled();
  });
});
