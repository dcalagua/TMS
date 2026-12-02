import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const ui = vi.hoisted(() => ({ notifySuccess: vi.fn(), notifyError: vi.fn() }));
vi.mock("../../lib/ui", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/ui")>()),
  ...ui,
}));

import { CashOnDeliverySettingsCard } from "./CashOnDeliverySettingsCard";

/** V98: los dos interruptores de «Cobranza contra entrega», leídos y guardados con PUT del objeto entero. */

let fetchMock: ReturnType<typeof vi.fn>;

function json(body: unknown) {
  return new Response(JSON.stringify(body), { status: 200, headers: { "content-type": "application/json" } });
}

function renderCard(canManage: boolean) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  render(
    <QueryClientProvider client={queryClient}>
      <CashOnDeliverySettingsCard companyId="c-1" canManage={canManage} />
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  ui.notifySuccess.mockClear();
  fetchMock = vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) =>
    init?.method === "PUT"
      ? json(JSON.parse(String(init.body)))
      : json({ collectOnFailedDelivery: false, collectWithoutDelivery: true }));
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("CashOnDeliverySettingsCard", () => {
  it("lee los dos interruptores y, sin permiso, no deja cambiarlos", async () => {
    renderCard(false);
    const failed = await screen.findByRole("switch", { name: "Permitir cobrar cuando la entrega falló" });
    const tasks = screen.getByRole("switch", { name: "Permitir tareas de cobro sin entrega" });
    expect(String(fetchMock.mock.calls[0][0])).toContain("/admin/companies/current/cash-on-delivery-settings");
    expect(failed).not.toBeChecked();
    expect(tasks).toBeChecked();
    expect(failed).toBeDisabled();
    expect(tasks).toBeDisabled();
    expect(screen.getByText(/lo cobrado reduce el saldo que pasa al pedido -R/)).toBeInTheDocument();
    expect(screen.getByText(/una deuda anterior/)).toBeInTheDocument();
  });

  it("con permiso guarda los dos valores con PUT", async () => {
    const user = userEvent.setup();
    renderCard(true);
    await user.click(await screen.findByRole("switch", { name: "Permitir cobrar cuando la entrega falló" }));

    await waitFor(() => expect(fetchMock.mock.calls.some(([, init]) => (init as RequestInit | undefined)?.method === "PUT")).toBe(true));
    const [, init] = fetchMock.mock.calls.find(([, call]) => (call as RequestInit | undefined)?.method === "PUT") as [string, RequestInit];
    expect(JSON.parse(String(init.body))).toEqual({ collectOnFailedDelivery: true, collectWithoutDelivery: true });
    await waitFor(() => expect(screen.getByRole("switch", { name: "Permitir cobrar cuando la entrega falló" })).toBeChecked());
    expect(ui.notifySuccess).toHaveBeenCalled();
  });
});
