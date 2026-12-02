import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

/**
 * «Reeditar»: la vista previa dice el número nuevo, lo pendiente y el saldo por cobrar; si el
 * backend no lo permite se dice por qué y no se deja enviar; al crear, se ofrece abrir el pedido.
 */

const ui = vi.hoisted(() => ({
  notifySuccess: vi.fn(),
  notifyError: vi.fn(),
  notifyWithAction: vi.fn(),
}));
vi.mock("../../lib/ui", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/ui")>()),
  ...ui,
}));

import { RedeliveryDrawer } from "./RedeliveryDrawer";
import { tomorrowIso } from "./orderAttempts";

const PREVIEW = {
  orderId: "o-1", orderNumber: "PV-100", status: "PARTIALLY_DELIVERED", nextOrderNumber: "PV-100-R1", attempt: 1,
  allowed: true, refusal: null, linesSource: "DELIVERY_LINES",
  lines: [{
    lineId: "l-1", lineNumber: 1, materialCode: "MAT-1", materialDescription: "Cemento", uom: "BOL",
    ordered: 10, delivered: 6, pending: 4,
  }],
  cashOnDelivery: { currency: "PEN", terms: 200, covered: 120, balance: 80 },
  originId: "or-1", originCode: "LIM", originName: "Almacén Lima",
};

let fetchMock: ReturnType<typeof vi.fn>;

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

function renderDrawer(props: Partial<Parameters<typeof RedeliveryDrawer>[0]> = {}) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  const onCreated = vi.fn();
  const onOpenOrder = vi.fn();
  render(
    <QueryClientProvider client={queryClient}>
      <RedeliveryDrawer companyId="c-1" orderId="o-1" orderNumber="PV-100" onClose={vi.fn()}
        onCreated={onCreated} onOpenOrder={onOpenOrder} {...props} />
    </QueryClientProvider>,
  );
  return { onCreated, onOpenOrder };
}

beforeEach(() => {
  ui.notifyWithAction.mockClear();
  fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    if (init?.method === "POST") return json({ id: "o-9", orderNumber: "PV-100-R1" }, 201);
    if (String(input).includes("/redelivery-preview")) return json(PREVIEW);
    return json({ content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 });
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("RedeliveryDrawer", () => {
  it("enseña el número nuevo, lo pendiente y el saldo por cobrar", async () => {
    renderDrawer();
    expect(await screen.findByText("PV-100-R1")).toBeInTheDocument();
    expect(screen.getByText("Cemento")).toBeInTheDocument();
    expect(screen.getByText("Saldo por cobrar")).toBeInTheDocument();
    expect(screen.getByDisplayValue(/LIM/)).toBeInTheDocument();
  });

  it("si el backend no lo permite, dice por qué y no deja crear", async () => {
    fetchMock.mockImplementation(async () => json({
      ...PREVIEW, allowed: false, refusal: "Registra primero las cantidades entregadas por producto.",
    }));
    renderDrawer();
    expect(await screen.findByText("Registra primero las cantidades entregadas por producto.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Crear reedición" })).toBeDisabled();
  });

  it("crea la reedición con la fecha y el motivo, sin origen si no cambió, y ofrece abrirla", async () => {
    const user = userEvent.setup();
    const { onCreated, onOpenOrder } = renderDrawer();
    await screen.findByText("PV-100-R1");

    await user.click(screen.getByRole("combobox", { name: /Motivo/ }));
    await user.click(await screen.findByRole("option", { name: "Cliente ausente" }));
    await user.click(screen.getByRole("button", { name: "Crear reedición" }));

    await waitFor(() => expect(onCreated).toHaveBeenCalled());
    const [url, init] = fetchMock.mock.calls.find(([, call]) => (call as RequestInit | undefined)?.method === "POST") as [string, RequestInit];
    expect(String(url)).toContain("/orders/o-1/redelivery");
    expect(JSON.parse(String(init.body))).toEqual({ serviceDate: tomorrowIso(), reasonCode: "CUSTOMER_ABSENT" });

    expect(ui.notifyWithAction).toHaveBeenCalled();
    const action = ui.notifyWithAction.mock.calls[0][1] as { onClick: () => void };
    action.onClick();
    expect(onOpenOrder).toHaveBeenCalledWith("o-9");
  });
});
