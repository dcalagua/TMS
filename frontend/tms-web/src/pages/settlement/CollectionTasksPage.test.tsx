import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { CollectionTask } from "../../shared/api/collectionTasksApi";

/**
 * «Tareas de cobro» (V98, ADR-046), con la API simulada en `fetch`: la lista con sus estados en español,
 * crear una tarea (destino del maestro), anular con motivo por `promptDialog`, quitar del viaje por
 * `confirmDialog`, asignar desde los candidatos, y el 409 `cod-feature-disabled` en palabras.
 */

let capabilities = ["CASH_ON_DELIVERY_VIEW", "CASH_ON_DELIVERY_RECORD"];
vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "VN", name: "Valle Norte" },
    hasCapability: (c: string) => capabilities.includes(c),
    hasPermission: () => true,
  }),
}));

const confirmDialog = vi.fn(async () => true);
const promptDialog = vi.fn(async () => "Pagó en tienda" as string | null);
const notifySuccess = vi.fn();
vi.mock("../../lib/ui", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/ui")>()),
  confirmDialog: (...args: unknown[]) => confirmDialog(...(args as [])),
  promptDialog: (...args: unknown[]) => promptDialog(...(args as [])),
  notifySuccess: (...args: unknown[]) => notifySuccess(...args),
  notifyError: vi.fn(),
}));

import { CollectionTasksPage } from "./CollectionTasksPage";

const TASK: CollectionTask = {
  id: "task-1", destinationId: "dest-1", destinationCode: "TDA-01", destinationName: "Bodega Rosita",
  customerName: "Rosa Quispe", documentType: "INVOICE", documentNumber: "F001-000456", currency: "PEN", amount: 350,
  acceptedMethods: ["CASH", "YAPE_PLIN"], dueDate: "2026-12-15", collectFrom: "2026-12-02", notes: null,
  source: "OFFICE", externalSource: null, externalReference: null, status: "PARTIAL", collected: 100, remaining: 250,
  tripId: "trip-1", tripStopId: "stop-1", shipmentNumber: "SH-00000042", tripStatus: "CONFIRMED",
  tripPlanningDate: "2026-12-03", assignmentSource: "AUTO", assignedAt: "2026-12-02T10:00:00Z",
  cancelReason: null, cancelledAt: null, version: 3, createdAt: "2026-12-02T09:00:00Z", updatedAt: "2026-12-02T10:00:00Z",
  collections: [],
};

const UNASSIGNED: CollectionTask = {
  ...TASK, id: "task-2", documentType: "RECEIPT", documentNumber: "B001-77", status: "OPEN", collected: 0, remaining: 80,
  amount: 80, tripId: null, tripStopId: null, shipmentNumber: null, tripStatus: null, tripPlanningDate: null,
  assignmentSource: null, assignedAt: null, version: 0,
};

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

function problem(status: number, code: string) {
  return new Response(JSON.stringify({ type: "about:blank", title: "x", status, code, detail: "x" }), {
    status, headers: { "content-type": "application/problem+json" },
  });
}

let fetchMock: ReturnType<typeof vi.fn>;
let createAnswer: () => Response;

function calls(method: string, fragment: string) {
  return fetchMock.mock.calls.filter(([input, init]) =>
    String(input).includes(fragment) && ((init as RequestInit | undefined)?.method ?? "GET") === method);
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter><CollectionTasksPage /></MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  capabilities = ["CASH_ON_DELIVERY_VIEW", "CASH_ON_DELIVERY_RECORD"];
  confirmDialog.mockClear();
  promptDialog.mockClear();
  notifySuccess.mockClear();
  createAnswer = () => json({ ...UNASSIGNED, id: "task-9", shipmentNumber: "SH-00000050", tripId: "trip-9" }, 201);
  fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = new URL(String(input));
    const method = init?.method ?? "GET";
    if (url.pathname.endsWith("/locations")) {
      return json({ content: [{ id: "dest-1", code: "TDA-01", name: "Bodega Rosita" }], totalElements: 1, totalPages: 1, number: 0, size: 20 });
    }
    if (url.pathname.endsWith("/collection-tasks") && method === "POST") return createAnswer();
    if (url.pathname.endsWith("/task-1/cancel")) return json({ ...TASK, status: "CANCELLED", cancelReason: "Pagó en tienda" });
    if (url.pathname.endsWith("/task-1/assignment") && method === "DELETE") return json({ ...TASK, tripId: null, shipmentNumber: null });
    if (url.pathname.endsWith("/task-2/assignment") && method === "PUT") return json({ ...UNASSIGNED, tripId: "trip-7", shipmentNumber: "SH-00000077" });
    if (url.pathname.endsWith("/task-2/trip-candidates")) {
      return json([{ tripId: "trip-7", shipmentNumber: "SH-00000077", tripNumber: null, planningDate: "2026-12-04", status: "DRAFT",
        stopId: "s-7", stopSequence: 2, driverName: "Juan Pérez", carrierName: null }]);
    }
    if (/\/collection-tasks\/task-\d$/.test(url.pathname)) {
      return json(url.pathname.endsWith("task-1") ? { ...TASK, collections: [] } : UNASSIGNED);
    }
    if (url.pathname.endsWith("/collection-tasks")) return json({ items: [TASK, UNASSIGNED], truncated: false });
    return json({});
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("CollectionTasksPage", () => {
  it("lista las tareas con su estado en español, lo que falta y el viaje", async () => {
    renderPage();
    const row = (await screen.findByText("Factura F001-000456")).closest("tr") as HTMLElement;
    expect(within(row).getByText("Parcial")).toBeInTheDocument();
    expect(within(row).getByText("SH-00000042")).toBeInTheDocument();
    expect(within(row).getByText(/Automática/)).toBeInTheDocument();
    const other = screen.getByText("Boleta B001-77").closest("tr") as HTMLElement;
    expect(within(other).getByText("Pendiente")).toBeInTheDocument();
    expect(within(other).getByText("Sin viaje")).toBeInTheDocument();
    expect(screen.getByText(/no cobra ni mueve dinero/)).toBeInTheDocument();
  });

  it("filtra por estado en el servidor", async () => {
    const user = userEvent.setup();
    renderPage();
    await screen.findByText("Factura F001-000456");
    await user.click(screen.getByRole("combobox", { name: "Estado" }));
    await user.click(await screen.findByRole("option", { name: "Cobrada" }));
    await waitFor(() => expect(fetchMock.mock.calls.some(([input]) =>
      new URL(String(input)).searchParams.get("status") === "COLLECTED")).toBe(true));
  });

  it("crea una tarea con el destino elegido del maestro y avisa a qué viaje se asignó", async () => {
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByRole("button", { name: "Nueva tarea" }));
    await user.click(await screen.findByRole("combobox", { name: /Destino/ }));
    await user.click(await screen.findByRole("option", { name: /Bodega Rosita/ }));
    await user.type(screen.getByRole("textbox", { name: /Cliente/ }), "Rosa Quispe");
    await user.type(screen.getByRole("textbox", { name: /Número de documento/ }), "F001-999");
    await user.type(screen.getByRole("textbox", { name: /Importe por cobrar/ }), "120,50");
    await user.click(screen.getByRole("checkbox", { name: "Cheque" }));
    await user.click(screen.getByRole("button", { name: "Crear tarea" }));

    await waitFor(() => expect(calls("POST", "/collection-tasks")).toHaveLength(1));
    const body = JSON.parse(String((calls("POST", "/collection-tasks")[0][1] as RequestInit).body));
    expect(body).toMatchObject({
      destinationId: "dest-1", customerName: "Rosa Quispe", documentType: "INVOICE", documentNumber: "F001-999",
      currency: "PEN", amount: 120.5, acceptedMethods: ["CASH", "TRANSFER", "YAPE_PLIN"], dueDate: null, collectFrom: null,
    });
    await waitFor(() => expect(notifySuccess).toHaveBeenCalledWith("Tarea creada y asignada al viaje SH-00000050"));
  });

  it("no envía nada con el formulario incompleto", async () => {
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByRole("button", { name: "Nueva tarea" }));
    await user.click(await screen.findByRole("button", { name: "Crear tarea" }));
    expect(await screen.findByText("Elige el destino donde se cobra.")).toBeInTheDocument();
    expect(calls("POST", "/collection-tasks")).toHaveLength(0);
  });

  it("con la función apagada en la empresa, el 409 cod-feature-disabled se explica", async () => {
    createAnswer = () => problem(409, "cod-feature-disabled");
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByRole("button", { name: "Nueva tarea" }));
    await user.click(await screen.findByRole("combobox", { name: /Destino/ }));
    await user.click(await screen.findByRole("option", { name: /Bodega Rosita/ }));
    await user.type(screen.getByRole("textbox", { name: /Cliente/ }), "Rosa");
    await user.type(screen.getByRole("textbox", { name: /Número de documento/ }), "F1");
    await user.type(screen.getByRole("textbox", { name: /Importe por cobrar/ }), "10");
    await user.click(screen.getByRole("button", { name: "Crear tarea" }));
    expect(await screen.findByText(/Las tareas de cobro sin entrega están desactivadas/)).toBeInTheDocument();
  });

  it("anular pide el motivo con promptDialog y envía la versión vista", async () => {
    const user = userEvent.setup();
    renderPage();
    await screen.findByText("Factura F001-000456");
    await user.click(screen.getByRole("button", { name: "Acciones de F001-000456" }));
    await user.click(await screen.findByRole("menuitem", { name: "Anular" }));
    await waitFor(() => expect(promptDialog).toHaveBeenCalledTimes(1));
    await waitFor(() => expect(calls("POST", "/task-1/cancel")).toHaveLength(1));
    expect(JSON.parse(String((calls("POST", "/task-1/cancel")[0][1] as RequestInit).body))).toEqual({ reason: "Pagó en tienda", version: 3 });
  });

  it("quitar del viaje pasa por confirmDialog y manda la versión en la query", async () => {
    const user = userEvent.setup();
    renderPage();
    await screen.findByText("Factura F001-000456");
    await user.click(screen.getByRole("button", { name: "Acciones de F001-000456" }));
    await user.click(await screen.findByRole("menuitem", { name: "Quitar del viaje" }));
    await waitFor(() => expect(confirmDialog).toHaveBeenCalledTimes(1));
    await waitFor(() => expect(calls("DELETE", "/task-1/assignment")).toHaveLength(1));
    expect(new URL(String(calls("DELETE", "/task-1/assignment")[0][0])).searchParams.get("version")).toBe("3");
  });

  it("asigna una tarea sin viaje a uno de los candidatos", async () => {
    const user = userEvent.setup();
    renderPage();
    await screen.findByText("Boleta B001-77");
    await user.click(screen.getByRole("button", { name: "Acciones de B001-77" }));
    await user.click(await screen.findByRole("menuitem", { name: "Asignar al viaje" }));
    await user.click(await screen.findByRole("button", { name: "Asignar al viaje SH-00000077" }));
    await waitFor(() => expect(calls("PUT", "/task-2/assignment")).toHaveLength(1));
    expect(JSON.parse(String((calls("PUT", "/task-2/assignment")[0][1] as RequestInit).body))).toEqual({ tripId: "trip-7", version: 0 });
    await waitFor(() => expect(notifySuccess).toHaveBeenCalledWith("Tarea asignada al viaje SH-00000077"));
  });

  it("sin permiso de registrar, no hay «Nueva tarea» ni acciones de escritura", async () => {
    capabilities = ["CASH_ON_DELIVERY_VIEW"];
    const user = userEvent.setup();
    renderPage();
    await screen.findByText("Factura F001-000456");
    expect(screen.queryByRole("button", { name: "Nueva tarea" })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Acciones de F001-000456" }));
    expect(await screen.findByRole("menuitem", { name: "Ver detalle" })).toBeInTheDocument();
    expect(screen.queryByRole("menuitem", { name: "Anular" })).not.toBeInTheDocument();
  });
});
