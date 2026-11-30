import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

/** «Avisos al cliente» en el pedido (ADR-032): el teléfono de avisos y la línea de tiempo de lo enviado. */

let capabilities: string[] = [];
vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "DEMO", name: "Demo" },
    hasCapability: (capability: string) => capabilities.includes(capability),
    hasPermission: () => false,
  }),
}));

import { OrderCustomerNotificationsPanel } from "./OrderCustomerNotificationsPanel";

const CONTACT = {
  orderId: "order-1", phone: null, optedOut: false, version: null,
  destinationContactName: "Rosa Díaz", destinationContactPhone: "+51 987 654 321",
  contactEmail: null, destinationContactEmail: "recepcion@tienda.pe",
};

const SENT = {
  id: "n-1", orderId: "order-1", orderNumber: "SO-1", tripId: "trip-1", shipmentNumber: "SH-1", stopId: "stop-1",
  eventType: "TRIP_DISPATCHED", channel: "WHATSAPP", recipientMasked: "+51 •••••321", status: "SENT", skipReason: null,
  body: "Hola Rosa, tu pedido SO-1 salió. Síguelo: [enlace de seguimiento]", provider: "LOG", providerMessageId: "log-1",
  attempts: 1, lastError: null, occurredAt: "2026-11-30T14:00:00Z", createdAt: "2026-11-30T14:00:00Z",
  sentAt: "2026-11-30T14:00:05Z", nextAttemptAt: null, hasTrackingLink: true,
};

let fetchMock: ReturnType<typeof vi.fn>;

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

function renderPanel() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <OrderCustomerNotificationsPanel companyId="company-1" orderId="order-1" />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  capabilities = ["CUSTOMER_NOTIFICATIONS_VIEW", "CUSTOMER_NOTIFICATIONS_MANAGE"];
  fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
    if (String(url).includes("/contact")) {
      if (init?.method === "PUT") return json({ ...CONTACT, ...JSON.parse(String(init.body)), version: 0 });
      return json(CONTACT);
    }
    return json({ content: [SENT], page: 0, size: 50, totalElements: 1 });
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("OrderCustomerNotificationsPanel", () => {
  it("shows the destination contact as the fallback and the notifications already sent", async () => {
    renderPanel();

    expect(await screen.findByText(/Si lo dejas vacío se usa el del destino: Rosa Díaz \+51 987 654 321/)).toBeInTheDocument();
    expect(await screen.findByText(/Hola Rosa, tu pedido SO-1 salió/)).toBeInTheDocument();
    expect(screen.getByText("Tu pedido salió")).toBeInTheDocument();
    expect(screen.getByText(/\+51 •••••321/)).toBeInTheDocument();
    const listCall = fetchMock.mock.calls.find(([url]) => !String(url).includes("/contact")) as [string];
    expect(listCall[0]).toMatch(/orderId=order-1/);
  });

  it("saves the order phone and the opt-out", async () => {
    renderPanel();
    const phone = await screen.findByRole("textbox", { name: "Teléfono para avisos" });
    fireEvent.change(phone, { target: { value: "+51 999 111 222" } });
    fireEvent.click(screen.getByRole("switch", { name: "El cliente no quiere recibir avisos de este pedido" }));
    fireEvent.click(screen.getByRole("button", { name: "Guardar" }));

    await waitFor(() => {
      const put = fetchMock.mock.calls.find(([, init]) => (init as RequestInit | undefined)?.method === "PUT");
      expect(put).toBeDefined();
      expect(JSON.parse(String((put![1] as RequestInit).body))).toEqual({
        phone: "+51 999 111 222", contactEmail: null, optedOut: true, version: null,
      });
    });
  });

  it("saves an email for notices (V86), refusing one that is not an address", async () => {
    renderPanel();
    expect(await screen.findByText("Si lo dejas vacío se usa el del destino: recepcion@tienda.pe")).toBeInTheDocument();
    const email = screen.getByRole("textbox", { name: "Correo para avisos" });
    fireEvent.change(email, { target: { value: "no es correo" } });
    expect(screen.getByText("No parece un correo válido.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Guardar" })).toBeDisabled();

    fireEvent.change(email, { target: { value: " cliente@correo.pe " } });
    fireEvent.click(screen.getByRole("button", { name: "Guardar" }));
    await waitFor(() => {
      const put = fetchMock.mock.calls.find(([, init]) => (init as RequestInit | undefined)?.method === "PUT");
      expect(put).toBeDefined();
      expect(JSON.parse(String((put![1] as RequestInit).body))).toEqual({
        phone: null, contactEmail: "cliente@correo.pe", optedOut: false, version: null,
      });
    });
  });

  it("is read-only without a managing capability", async () => {
    capabilities = ["CUSTOMER_NOTIFICATIONS_VIEW"];
    renderPanel();
    expect(await screen.findByRole("textbox", { name: "Teléfono para avisos" })).toBeDisabled();
    expect(screen.queryByRole("button", { name: "Guardar" })).not.toBeInTheDocument();
  });
});
