import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { OrderConnectorEventView, OrderConnectorView } from "../../shared/api/orderConnectorsApi";
import { OrderConnectorsPanel } from "./OrderConnectorsPanel";
import { axe } from "../../a11y/axe";

/**
 * «Conectores de pedidos» (ADR-038): la lista, el registro de eventos con su reintento y el asistente de
 * alta con los pasos de cada plataforma. La red se sustituye por un `fetch` falso.
 */

function connector(overrides: Partial<OrderConnectorView> = {}): OrderConnectorView {
  return {
    id: "c-1", type: "SHOPIFY", name: "Tienda Lima", externalSource: "SHOPIFY-1A2B3C4D", enabled: true,
    integrationClientId: "ic-1", originId: "o-1", originCode: "CD-LIMA", defaultPriority: "NORMAL",
    serviceDateOffsetDays: 1, markReadyForPlanning: false, defaultCountry: "PE", geocodeDestinations: false,
    acceptStatuses: "paid,partially_paid,authorized", cancelStatuses: "", odooBaseUrl: null, odooDatabase: null,
    odooUsername: null, odooWriteBack: false, keyConfigured: true, secretHint: "Q2fA",
    webhookPath: "/integration/v1/connectors/c-1/shopify", webhookUrl: null, pollCursor: null, lastPolledAt: null,
    lastPollError: null, lastEventAt: "2026-11-30T15:00:00Z", createdAt: "2026-11-30T14:00:00Z",
    updatedAt: "2026-11-30T14:00:00Z", version: 0,
    ...overrides,
  };
}

const FAILED_EVENT: OrderConnectorEventView = {
  id: "e-1", connectorId: "c-1", topic: "orders/create", externalId: "5813249876123", externalNumber: "#1001",
  status: "FAILED", detail: "La dirección no trae país y el conector no tiene país por defecto.", orderId: null,
  orderNumber: null, attempts: 1, sourceUpdatedAt: null, receivedAt: "2026-11-30T15:00:00Z", processedAt: null,
  writtenBackAt: null, retryable: true,
};

let fetchMock: ReturnType<typeof vi.fn>;
let connectors: OrderConnectorView[];

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

function renderPanel(canManage = true) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <OrderConnectorsPanel companyId="company-1" canManage={canManage} />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function calls(method: string, fragment: string) {
  return fetchMock.mock.calls.filter(([url, init]) => String(url).includes(fragment)
    && ((init as RequestInit | undefined)?.method ?? "GET") === method);
}

beforeEach(() => {
  connectors = [
    connector(),
    connector({ id: "c-2", type: "ODOO", name: "Odoo Andina", externalSource: "ODOO-9F8E7D6C", enabled: false,
      keyConfigured: false, webhookPath: null, odooBaseUrl: "https://andina.odoo.com", odooDatabase: "andina",
      odooUsername: "tms@andina.pe", lastEventAt: null }),
  ];
  fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
    const path = String(url);
    const method = init?.method ?? "GET";
    if (path.includes("/events/e-1/retry")) return json({ ...FAILED_EVENT, status: "CREATED", orderNumber: "TO-000123", retryable: false, attempts: 2 });
    if (path.includes("/order-connectors/c-1/events")) return json({ content: [FAILED_EVENT], page: 0, size: 25, totalElements: 1 });
    if (path.includes("/locations")) {
      return json({ content: [{ id: "o-1", code: "CD-LIMA", name: "CD Lima" }], page: 0, size: 200, totalElements: 1 });
    }
    if (path.endsWith("/order-connectors") && method === "POST") {
      const body = JSON.parse(String(init?.body));
      return json(connector({ id: "c-3", name: body.name, type: body.type, webhookPath: "/integration/v1/connectors/c-3/shopify" }), 201);
    }
    if (path.endsWith("/order-connectors")) return json(connectors);
    return json({});
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("OrderConnectorsPanel", () => {
  it("lists each connector with its platform, source, origin and state", async () => {
    renderPanel();

    expect(await screen.findByText("Tienda Lima")).toBeInTheDocument();
    expect(screen.getByText("Odoo Andina")).toBeInTheDocument();
    expect(screen.getByText("SHOPIFY-1A2B3C4D")).toBeInTheDocument();
    expect(screen.getAllByText("CD-LIMA").length).toBeGreaterThan(0);
    expect(screen.getByText("Activo")).toBeInTheDocument();
    expect(screen.getByText("Inactivo")).toBeInTheDocument();
    expect(screen.getByText("Sin clave")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Nuevo conector" })).toBeInTheDocument();
  });

  it("without the manage permission there is no way to create or change a connector", async () => {
    renderPanel(false);
    expect(await screen.findByText("Tienda Lima")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Nuevo conector" })).not.toBeInTheDocument();
    fireEvent.click(screen.getAllByRole("button", { name: "Abrir menú de acciones" })[0]);
    expect(await screen.findByText("Registro de eventos")).toBeInTheDocument();
    expect(screen.queryByText("Configurar")).not.toBeInTheDocument();
  });

  it("the event log shows why an event failed and retries it", async () => {
    renderPanel();
    await screen.findByText("Tienda Lima");
    fireEvent.click(screen.getAllByRole("button", { name: "Abrir menú de acciones" })[0]);
    fireEvent.click(await screen.findByText("Registro de eventos"));

    expect(await screen.findByText("#1001")).toBeInTheDocument();
    expect(screen.getByText("La dirección no trae país y el conector no tiene país por defecto.")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Reintentar evento #1001" }));

    await waitFor(() => expect(calls("POST", "/order-connectors/c-1/events/e-1/retry")).toHaveLength(1));
  });

  it("the wizard shows the Shopify steps and creates the connector with its key and default statuses", async () => {
    renderPanel();
    await screen.findByText("Tienda Lima");
    fireEvent.click(screen.getByRole("button", { name: "Nuevo conector" }));

    const drawer = await screen.findByRole("dialog");
    fireEvent.click(within(drawer).getByRole("radio", { name: /Shopify/ }));
    expect(within(drawer).getByText(/Configuración › Notificaciones › Webhooks/)).toBeInTheDocument();
    expect(within(drawer).getByText("La URL del webhook aparece al crear el conector.")).toBeInTheDocument();

    fireEvent.change(within(drawer).getByLabelText(/Nombre del conector/), { target: { value: "Tienda Arequipa" } });
    fireEvent.change(within(drawer).getByLabelText(/Clave de firma/), { target: { value: "shpss_0123456789abcdef" } });
    fireEvent.mouseDown(within(drawer).getByRole("combobox", { name: /Origen/ }));
    fireEvent.click(await screen.findByRole("option", { name: /CD-LIMA/ }));
    fireEvent.click(within(drawer).getByRole("button", { name: "Crear conector" }));

    await waitFor(() => expect(calls("POST", "/order-connectors")).toHaveLength(1));
    const body = JSON.parse(String((calls("POST", "/order-connectors")[0][1] as RequestInit).body));
    expect(body).toMatchObject({
      type: "SHOPIFY", name: "Tienda Arequipa", originId: "o-1", secret: "shpss_0123456789abcdef",
      acceptStatuses: "paid,partially_paid,authorized", cancelStatuses: "",
    });
    expect(body.odooBaseUrl).toBeUndefined();
  });

  it("choosing Odoo asks for the server, the database and the user instead of a webhook", async () => {
    renderPanel();
    await screen.findByText("Tienda Lima");
    fireEvent.click(screen.getByRole("button", { name: "Nuevo conector" }));
    const drawer = await screen.findByRole("dialog");
    fireEvent.click(within(drawer).getByRole("radio", { name: /Odoo/ }));

    expect(within(drawer).getByLabelText(/URL de Odoo/)).toBeInTheDocument();
    expect(within(drawer).getByLabelText(/Base de datos/)).toBeInTheDocument();
    expect(within(drawer).getByLabelText(/Clave API de Odoo/)).toBeInTheDocument();
    expect(within(drawer).queryByText("La URL del webhook aparece al crear el conector.")).not.toBeInTheDocument();
    expect((within(drawer).getByLabelText(/Estados que crean pedidos/) as HTMLInputElement).value).toBe("assigned,confirmed");
  });
});

// E3: barrida de accesibilidad de las pantallas nuevas. axe cubre una parte de la WCAG (nombres,
// etiquetas, roles, ARIA); el contraste y el orden de foco se miran en el navegador.
describe("accesibilidad (axe)", () => {
  it("no tiene violaciones detectables con los datos cargados", async () => {
    const { container } = renderPanel();
    await screen.findByText("Tienda Lima");
    expect(await axe(container)).toHaveNoViolations();
  });
});
