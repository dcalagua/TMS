import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { OrderTypeView } from "../../shared/api/numberingApi";

/**
 * Tipos de pedido (V94, ADR-042) y la numeración propia de un origen: la lista con su prefijo y un
 * número de ejemplo, el alta que envía el código y el prefijo en mayúsculas, y el panel del origen
 * que muestra el próximo número y guarda el prefijo con su propio PUT.
 */

let permissions: string[] = ["masterdata.location:read", "masterdata.location:manage"];

vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "VN", name: "Valle Norte" },
    hasCapability: () => true,
    hasPermission: (p: string) => permissions.includes(p),
  }),
}));

import { OrderTypesPage } from "./OrderTypesPage";
import { OriginShipmentNumberingPanel } from "./OriginShipmentNumberingPanel";

const PV: OrderTypeView = {
  id: "ot-1", code: "PV", name: "Pedido de venta", numberPrefix: "PV-", active: true, version: 0,
  createdAt: "2026-12-01T05:00:00Z", updatedAt: "2026-12-01T05:00:00Z",
};

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

let fetchMock: ReturnType<typeof vi.fn>;
let numbering: Array<{ originId: string; prefix: string; lastValue: number; nextNumber: string }> = [];

beforeEach(() => {
  permissions = ["masterdata.location:read", "masterdata.location:manage"];
  numbering = [];
  fetchMock = vi.fn(async (input: string, init?: RequestInit) => {
    const url = new URL(input);
    if (url.pathname.endsWith("/masterdata/order-types") && (!init || !init.method || init.method === "GET")) {
      return json([PV]);
    }
    if (url.pathname.endsWith("/masterdata/order-types") && init?.method === "POST") {
      const body = JSON.parse(String(init.body)) as Record<string, unknown>;
      return json({ ...PV, id: "ot-2", ...body }, 201);
    }
    if (url.pathname.endsWith("/planning/origin-shipment-numbering")) return json(numbering);
    if (url.pathname.includes("/planning/origin-shipment-numbering/") && init?.method === "PUT") {
      const body = JSON.parse(String(init.body)) as { prefix: string };
      numbering = [{ originId: "origin-1", prefix: body.prefix, lastValue: 0, nextNumber: `${body.prefix}00000001` }];
      return json(numbering[0]);
    }
    return new Response("{}", { status: 404 });
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

function renderWith(node: React.ReactNode) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>{node}</MemoryRouter>
    </QueryClientProvider>,
  );
}

describe("OrderTypesPage", () => {
  it("lists each type with its prefix and a number example", async () => {
    renderWith(<OrderTypesPage />);
    expect(await screen.findByText("Pedido de venta")).toBeInTheDocument();
    expect(screen.getByText("PV-")).toBeInTheDocument();
    expect(screen.getByText("PV-00001234")).toBeInTheDocument();
  });

  it("creates a type with the code and prefix in upper case", async () => {
    const user = userEvent.setup();
    renderWith(<OrderTypesPage />);
    await screen.findByText("Pedido de venta");
    await user.click(screen.getByRole("button", { name: /Nuevo tipo/ }));
    await user.type(screen.getByRole("textbox", { name: /Código/ }), "tr");
    await user.type(screen.getByRole("textbox", { name: /Nombre/ }), "Traslado");
    await user.type(screen.getByRole("textbox", { name: /Prefijo/ }), "tr-");
    await user.click(screen.getByRole("button", { name: /Crear tipo/ }));

    await waitFor(() => {
      const post = fetchMock.mock.calls.find(([, init]) => (init as RequestInit | undefined)?.method === "POST");
      expect(post).toBeDefined();
      expect(JSON.parse(String((post![1] as RequestInit).body))).toMatchObject({ code: "TR", name: "Traslado", numberPrefix: "TR-" });
    });
  });

  it("offers no creation without the master-data permission", async () => {
    permissions = ["masterdata.location:read"];
    renderWith(<OrderTypesPage />);
    await screen.findByText("Pedido de venta");
    expect(screen.queryByRole("button", { name: /Nuevo tipo/ })).not.toBeInTheDocument();
  });
});

describe("OriginShipmentNumberingPanel", () => {
  it("shows the company numbering until a prefix is saved, then the origin's next number", async () => {
    const user = userEvent.setup();
    renderWith(<OriginShipmentNumberingPanel companyId="company-1" originId="origin-1" canManage />);
    expect(await screen.findByText("Numeración de la empresa")).toBeInTheDocument();

    await user.type(screen.getByRole("textbox", { name: /Prefijo de envío/ }), "cal-");
    await user.click(screen.getByRole("button", { name: /Guardar prefijo/ }));

    expect(await screen.findByText("CAL-00000001")).toBeInTheDocument();
    const put = fetchMock.mock.calls.find(([, init]) => (init as RequestInit | undefined)?.method === "PUT");
    expect(JSON.parse(String((put![1] as RequestInit).body))).toEqual({ prefix: "CAL-" });
  });
});
