import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const ui = vi.hoisted(() => ({ notifySuccess: vi.fn(), notifyError: vi.fn() }));
vi.mock("../../lib/ui", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/ui")>()),
  ...ui,
}));

import { OrderRedeliverySettingsCard } from "./OrderRedeliverySettingsCard";

let fetchMock: ReturnType<typeof vi.fn>;

function json(body: unknown) {
  return new Response(JSON.stringify(body), { status: 200, headers: { "content-type": "application/json" } });
}

function renderCard(canManage: boolean) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  render(
    <QueryClientProvider client={queryClient}>
      <OrderRedeliverySettingsCard companyId="c-1" canManage={canManage} />
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  fetchMock = vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) =>
    init?.method === "PUT" ? json(JSON.parse(String(init.body))) : json({ redeliveryMode: "REOPEN" }));
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("OrderRedeliverySettingsCard", () => {
  it("lee el modo actual y, sin permiso, no deja cambiarlo", async () => {
    renderCard(false);
    expect(await screen.findByText("Reabrir el mismo pedido (actual)")).toBeInTheDocument();
    expect(String(fetchMock.mock.calls[0][0])).toContain("/admin/companies/current/order-redelivery");
    expect(screen.getByRole("combobox", { name: /Entrega fallida o parcial/ })).toHaveAttribute("aria-disabled", "true");
  });

  it("con permiso guarda el modo con PUT", async () => {
    const user = userEvent.setup();
    renderCard(true);
    await user.click(await screen.findByRole("combobox", { name: /Entrega fallida o parcial/ }));
    await user.click(await screen.findByRole("option", { name: "Crear un pedido de reedición (-R1, -R2…)" }));

    await waitFor(() => expect(fetchMock.mock.calls.some(([, init]) => (init as RequestInit | undefined)?.method === "PUT")).toBe(true));
    const [, init] = fetchMock.mock.calls.find(([, call]) => (call as RequestInit | undefined)?.method === "PUT") as [string, RequestInit];
    expect(JSON.parse(String(init.body))).toEqual({ redeliveryMode: "REDELIVERY_ORDER" });
    expect(await screen.findByText(/«Reabrir» deja de ofrecerse/)).toBeInTheDocument();
  });
});
