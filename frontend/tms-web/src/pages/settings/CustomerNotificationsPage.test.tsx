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
import { axe } from "../../a11y/axe";

function policy(eventType: CustomerNotificationPolicy["eventType"], overrides: Partial<CustomerNotificationPolicy> = {}): CustomerNotificationPolicy {
  const body = "Hola {{cliente}}, tu pedido {{pedido}} salió. Llega {{eta}}. Síguelo: {{enlace}}";
  return {
    eventType, configured: false, enabled: false, channel: "WHATSAPP", recipientRule: "ORDER_THEN_DESTINATION",
    templateBody: body, defaultTemplateBody: body, templateKey: null, includeTrackingLink: true,
    etaThresholdMinutes: eventType === "ETA_UPDATED" ? 30 : null, version: null, updatedAt: null,
    channels: ["WHATSAPP"], suggestedTemplateKey: "tms_pedido_despachado", emailTemplateKey: "tms-aviso-despachado",
    ...overrides,
  };
}

const SETTINGS: CustomerNotificationSettings = {
  provider: "LOG",
  providerReady: true,
  dispatchEnabled: true,
  emailProvider: "MAILHUB",
  emailProviderReady: true,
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

function renderPage(path = "/settings/customer-notifications") {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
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

  it("sends a policy through several channels: chips toggle, the email template is named, the pack is one click", async () => {
    renderPage();
    expect(await screen.findByText("Correo por EBIM MailHub")).toBeInTheDocument();
    fireEvent.click((await screen.findAllByRole("button", { name: "Editar" }))[0]);

    const channels = await screen.findByRole("group", { name: "Canales" });
    const email = within(channels).getByRole("button", { name: "Correo" });
    expect(email).toHaveAttribute("aria-pressed", "false");
    fireEvent.click(email);
    expect(email).toHaveAttribute("aria-pressed", "true");
    expect(screen.getByText(/Por correo sale la plantilla «tms-aviso-despachado» de MailHub/)).toBeInTheDocument();
    // The last channel cannot be taken away.
    fireEvent.click(within(channels).getByRole("button", { name: "WhatsApp" }));
    fireEvent.click(email);
    expect(email).toHaveAttribute("aria-pressed", "true");
    fireEvent.click(within(channels).getByRole("button", { name: "WhatsApp" }));

    fireEvent.click(screen.getByRole("button", { name: "Usar la plantilla del paquete: tms_pedido_despachado" }));
    expect(screen.getByRole("textbox", { name: /Plantilla aprobada de WhatsApp/ })).toHaveValue("tms_pedido_despachado");

    fetchMock.mockImplementationOnce(async (_url: string, init?: RequestInit) => json({
      ...SETTINGS.policies[0], ...JSON.parse(String(init?.body)), configured: true, version: 1,
    }));
    fireEvent.click(screen.getByRole("button", { name: "Guardar" }));
    await vi.waitFor(() => expect(fetchMock.mock.calls.some(([, init]) => (init as RequestInit | undefined)?.method === "PUT")).toBe(true));
    const put = fetchMock.mock.calls.find(([, init]) => (init as RequestInit | undefined)?.method === "PUT") as [string, RequestInit];
    expect(put[0]).toMatch(/\/customer-notifications\/policies\/TRIP_DISPATCHED$/);
    const body = JSON.parse(String(put[1].body));
    expect(body.channels).toEqual(["WHATSAPP", "EMAIL"]);
    expect(body.channel).toBe("WHATSAPP");
    expect(body.templateKey).toBe("tms_pedido_despachado");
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

// E3: barrida de accesibilidad de las pantallas nuevas. axe cubre una parte de la WCAG (nombres,
// etiquetas, roles, ARIA); el contraste y el orden de foco se miran en el navegador.
describe("accesibilidad (axe)", () => {
  it("no tiene violaciones detectables con los datos cargados", async () => {
    const { container } = renderPage();
    await screen.findByText("Tu pedido salió");
    expect(await axe(container)).toHaveNoViolations();
  });
});

// «Canal WhatsApp Business (Meta)»: el estado sale de lo que el backend expone y nunca se inventa.
describe("Canal WhatsApp", () => {
  it("in demo mode says notices never leave the system and nothing is configured, and lists the seven templates", async () => {
    renderPage("/settings/customer-notifications?tab=whatsapp");

    expect(await screen.findByText("Modo demostración: los avisos se registran y no salen del sistema")).toBeInTheDocument();
    expect(screen.queryByText("WhatsApp Business (Meta) configurado en este servidor")).not.toBeInTheDocument();
    expect(screen.getAllByText("Pendiente: se configura en la puesta en marcha")).toHaveLength(5);
    expect(screen.getByText(/Lo configura EBIM en la puesta en marcha/)).toBeInTheDocument();

    const cards = screen.getAllByRole("article");
    expect(cards).toHaveLength(7);
    expect(screen.getAllByText("Lista para enviar a Meta")).toHaveLength(7);
    const dispatched = screen.getByRole("article", { name: "Plantilla tms_pedido_despachado" });
    expect(within(dispatched).getByText(/Hola María, tu pedido TO-000123 de Distribuidora Andina ya salió/)).toBeInTheDocument();
    expect(within(dispatched).getByText("Seguir mi pedido")).toBeInTheDocument();
    expect(within(screen.getByRole("article", { name: "Plantilla tms_conductor_llego" })).queryByText("Seguir mi pedido")).not.toBeInTheDocument();
  });

  it("shows the Meta connection as configured only when the backend says WhatsApp Business is ready, and marks the assigned template", async () => {
    fetchMock.mockImplementation(async (url: string) => {
      if (String(url).includes("/customer-notifications/settings")) {
        return json({
          ...SETTINGS, provider: "WHATSAPP_CLOUD", providerReady: true,
          policies: SETTINGS.policies.map((item) => (item.eventType === "TRIP_DISPATCHED" ? { ...item, templateKey: "tms_pedido_despachado" } : item)),
        });
      }
      return json({ content: [], page: 0, size: 25, totalElements: 0 });
    });
    renderPage("/settings/customer-notifications?tab=whatsapp");

    expect(await screen.findByText("WhatsApp Business (Meta) configurado en este servidor")).toBeInTheDocument();
    expect(screen.getAllByText("Configurado en el servidor")).toHaveLength(5);
    expect(within(screen.getByRole("article", { name: "Plantilla tms_pedido_despachado" })).getByText("Asignada al aviso")).toBeInTheDocument();
    expect(screen.getAllByText("Asignada al aviso")).toHaveLength(1);
  });

  it("says the credentials are missing when WhatsApp Business is chosen but not ready", async () => {
    fetchMock.mockImplementation(async (url: string) => {
      if (String(url).includes("/customer-notifications/settings")) return json({ ...SETTINGS, provider: "WHATSAPP_CLOUD", providerReady: false });
      return json({ content: [], page: 0, size: 25, totalElements: 0 });
    });
    renderPage("/settings/customer-notifications?tab=whatsapp");
    expect(await screen.findByText("WhatsApp Business elegido, pero faltan sus credenciales en el servidor")).toBeInTheDocument();
  });

  it("has no detectable accessibility violations", async () => {
    const { container } = renderPage("/settings/customer-notifications?tab=whatsapp");
    await screen.findByText("Plantillas predeterminadas");
    expect(await axe(container)).toHaveNoViolations();
  });
});
