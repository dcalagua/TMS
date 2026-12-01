import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

/**
 * «Cobro contra entrega» de un pedido (V93, ADR-041): se lee con `orders.order:read`, se fija con
 * `orders.order:manage`; sin términos, el pedido dice que no hay nada que cobrar (204).
 */

vi.mock("../../lib/ui", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/ui")>()),
  notifySuccess: vi.fn(),
  notifyError: vi.fn(),
  confirmDialog: vi.fn(async () => true),
}));

import { OrderCashOnDeliverySection } from "./OrderCashOnDeliverySection";

const TERMS = {
  orderId: "o-1", currency: "PEN", amount: 150, acceptedMethods: ["CASH", "YAPE_PLIN"], source: "INTEGRATION",
  notes: null, version: 2, updatedAt: "2026-11-30T15:00:00Z",
};

let fetchMock: ReturnType<typeof vi.fn>;

function renderSection(canEdit: boolean) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <OrderCashOnDeliverySection companyId="company-1" orderId="o-1" canEdit={canEdit} />
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  fetchMock = vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) => {
    if (init?.method === "PUT") {
      const body = JSON.parse(String(init.body));
      return new Response(JSON.stringify({ ...TERMS, ...body, source: "OFFICE", version: 0 }), {
        status: 200, headers: { "content-type": "application/json" },
      });
    }
    return new Response(null, { status: 204 });
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("OrderCashOnDeliverySection", () => {
  it("sin términos (204) dice que no hay nada que cobrar, y sin permiso no ofrece agregarlos", async () => {
    renderSection(false);
    expect(await screen.findByText("Este pedido no tiene nada que cobrar en la entrega.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Agregar cobro" })).not.toBeInTheDocument();
  });

  it("muestra el importe, los medios y que llegó del ERP", async () => {
    fetchMock.mockImplementation(async () => new Response(JSON.stringify(TERMS), {
      status: 200, headers: { "content-type": "application/json" },
    }));
    renderSection(false);
    expect(await screen.findByText("Efectivo")).toBeInTheDocument();
    expect(screen.getByText("Yape/Plin")).toBeInTheDocument();
    expect(screen.getByText(/Enviado por el ERP/)).toBeInTheDocument();
  });

  it("con permiso los fija con PUT: moneda, importe y los medios marcados", async () => {
    renderSection(true);
    fireEvent.click(await screen.findByRole("button", { name: "Agregar cobro" }));
    fireEvent.change(screen.getByLabelText("Importe a cobrar"), { target: { value: "99,90" } });
    fireEvent.click(screen.getByRole("checkbox", { name: "Transferencia" }));
    fireEvent.click(screen.getByRole("button", { name: "Guardar cobro" }));

    await waitFor(() => expect(fetchMock.mock.calls.some(([, init]) => (init as RequestInit | undefined)?.method === "PUT")).toBe(true));
    const [url, init] = fetchMock.mock.calls.find(([, call]) => (call as RequestInit | undefined)?.method === "PUT") as [string, RequestInit];
    expect(url).toContain("/orders/o-1/cash-on-delivery");
    expect(JSON.parse(String(init.body))).toEqual({
      currency: "PEN", amount: 99.9, acceptedMethods: ["CASH", "TRANSFER", "YAPE_PLIN"], notes: null,
    });
  });

  it("no guarda un importe con más de dos decimales", async () => {
    renderSection(true);
    fireEvent.click(await screen.findByRole("button", { name: "Agregar cobro" }));
    fireEvent.change(screen.getByLabelText("Importe a cobrar"), { target: { value: "10.123" } });
    fireEvent.click(screen.getByRole("button", { name: "Guardar cobro" }));
    expect(await screen.findByText("Escribe un importe mayor que cero, con dos decimales como mucho.")).toBeInTheDocument();
    expect(fetchMock.mock.calls.some(([, init]) => (init as RequestInit | undefined)?.method === "PUT")).toBe(false);
  });
});
