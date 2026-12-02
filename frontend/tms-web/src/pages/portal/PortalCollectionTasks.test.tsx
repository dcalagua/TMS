import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { PortalCashOnDelivery, PortalCollectionTask } from "../../shared/api/portalApi";
import { emulatePhoneViewport } from "../../test/phoneViewport";
import { createMemoryStore } from "./offline/memoryStore";
import { applyOutboxOverlay, type ShownOrder, type ShownStop } from "./offline/overlay";
import { PortalOfflineProvider } from "./offline/PortalOfflineProvider";
import type { ExecutionOutboxEntry } from "./offline/types";
import { PortalCollectionTasks } from "./PortalCollectionTasks";
import { PortalDeliveryDrawer } from "./PortalDeliveryDrawer";
import { takesCollection, taskAsCashOnDelivery, validateTaskCollection } from "./portalCollection";

/**
 * V98 en el portal, en un teléfono de 390 px: las tareas de cobro de una parada («Cobros pendientes»)
 * se cobran tras «Llegué», por la misma cola sin señal que los cobros de pedido (`COLLECT_TASK`, con su
 * `Idempotency-Key` y su voucher), y una entrega fallida admite cobro solo si la empresa lo permite.
 */

const COMPANY = "11111111-1111-4111-8111-111111111111";
const TRIP = "22222222-2222-4222-8222-222222222222";
const STOP = "33333333-3333-4333-8333-333333333333";
const USER = "u-1";

const TASK: PortalCollectionTask = {
  taskId: "task-1", customerName: "Rosa Quispe", documentType: "INVOICE", documentNumber: "F001-000456",
  currency: "PEN", amount: 350, acceptedMethods: ["CASH", "YAPE_PLIN"], dueDate: "2026-12-15", notes: "Antes de descargar",
  collected: 100, remaining: 250, status: "PARTIAL", collections: [],
};

function stopWith(executionStatus: ShownStop["executionStatus"], tasks: PortalCollectionTask[] = [TASK]): ShownStop {
  return {
    stopId: STOP, sequence: 1, destinationName: "Bodega Rosita", address: null, documents: [], orders: [],
    executionStatus, allowedExecutionTransitions: [], pendingSync: false, syncFailed: false, collectionTasks: tasks,
  };
}

let store: ReturnType<typeof createMemoryStore>;
let fetchMock: ReturnType<typeof vi.fn>;

function wrap(children: React.ReactNode) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <PortalOfflineProvider userId={USER} store={store} send={() => Promise.reject(new TypeError("Failed to fetch"))}>
        {children}
      </PortalOfflineProvider>
    </QueryClientProvider>,
  );
}

function tasks(stop: ShownStop, onSaved = vi.fn(), canCollect = true) {
  return wrap(
    <PortalCollectionTasks companyId={COMPANY} tripId={TRIP} shipmentNumber="SH-0042" stop={stop}
      stopLabel="Parada 1" canCollect={canCollect} evidenceEnabled onSaved={onSaved} />,
  );
}

beforeEach(() => {
  emulatePhoneViewport(390);
  store = createMemoryStore();
  fetchMock = vi.fn();
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("«Cobros pendientes» de una parada", () => {
  it("sin tareas no pinta nada", () => {
    const { container } = tasks(stopWith("ARRIVED", []));
    expect(container).toBeEmptyDOMElement();
  });

  it("antes de «Llegué» se ven, pero no se cobran", () => {
    tasks(stopWith("PENDING"));
    expect(screen.getByText("Cobros pendientes")).toBeInTheDocument();
    expect(screen.getByText("Factura F001-000456")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Cobrar F001-000456/ })).not.toBeInTheDocument();
    expect(screen.getByText("Marca «Llegué» para registrar los cobros de esta parada.")).toBeInTheDocument();
  });

  it("una tarea cobrada o anulada no ofrece «Cobrar»", () => {
    tasks(stopWith("ARRIVED", [{ ...TASK, status: "COLLECTED", remaining: 0, collected: 350 }]));
    expect(screen.getByText("Cobrada")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Cobrar F001-000456/ })).not.toBeInTheDocument();
  });

  it("sin señal, el cobro queda en la cola como COLLECT_TASK con su clave, y ya resta de lo que falta", async () => {
    vi.spyOn(navigator, "onLine", "get").mockReturnValue(false);
    const onSaved = vi.fn();
    tasks(stopWith("ARRIVED"), onSaved);
    await userEvent.click(screen.getByRole("button", { name: "Cobrar F001-000456" }));

    expect(screen.getByRole("dialog", { name: "Cobrar Factura F001-000456" })
      .closest(".MuiDrawer-root")?.className).toContain("MuiDrawer-anchorBottom");
    expect(screen.getByLabelText("Importe cobrado (PEN)")).toHaveValue("250.00");
    expect(screen.queryByRole("button", { name: "Crédito" })).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Yape/Plin" }));
    await userEvent.type(screen.getByLabelText("N.º de operación (opcional)"), "OP-1");
    await userEvent.click(screen.getByRole("button", { name: "Guardar cobro sin conexión" }));

    await waitFor(() => expect(onSaved).toHaveBeenCalledWith("queued"));
    expect(fetchMock).not.toHaveBeenCalled();
    const [entry] = [...store.outbox.values()] as ExecutionOutboxEntry[];
    expect(entry.idempotencyKey).toMatch(/^[0-9a-f-]{36}$/);
    expect(entry.action).toMatchObject({
      type: "COLLECT_TASK", stopId: STOP, taskId: "task-1",
      input: { method: "YAPE_PLIN", amount: 250, currency: "PEN", reference: "OP-1" },
    });

    const shown = applyOutboxOverlay({
      trip: { tripId: TRIP, status: "IN_TRANSIT" }, evidenceEnabled: true, incidents: [],
      stops: [{ stopId: STOP, documents: [], orders: [], collectionTasks: [TASK] }],
    } as never, [entry]);
    expect(shown.stops[0].collectionTasks?.[0]).toMatchObject({ remaining: 0, collected: 350, status: "COLLECTED" });
    expect(shown.stops[0].collectionTasks?.[0].collections[0].id).toBe(`pending-${entry.id}`);
  });

  it("no deja cobrar más de lo que falta del documento", async () => {
    vi.spyOn(navigator, "onLine", "get").mockReturnValue(false);
    tasks(stopWith("ARRIVED"));
    await userEvent.click(screen.getByRole("button", { name: "Cobrar F001-000456" }));
    const amount = screen.getByLabelText("Importe cobrado (PEN)");
    await userEvent.clear(amount);
    await userEvent.type(amount, "251");
    await userEvent.click(screen.getByRole("button", { name: "Guardar cobro sin conexión" }));
    expect(await screen.findByText(/No se puede cobrar más de lo que falta del documento/)).toBeInTheDocument();
    expect(store.outbox.size).toBe(0);
  });

  it("con señal envía el multipart al endpoint de la tarea con su Idempotency-Key", async () => {
    fetchMock.mockResolvedValue(new Response(JSON.stringify({
      trip: { tripId: TRIP, shipmentNumber: "SH-0042", status: "IN_TRANSIT" }, evidenceEnabled: true, stops: [], incidents: [],
    }), { status: 200, headers: { "content-type": "application/json" } }));
    const onSaved = vi.fn();
    tasks(stopWith("IN_SERVICE"), onSaved);
    await userEvent.click(screen.getByRole("button", { name: "Cobrar F001-000456" }));
    await userEvent.click(screen.getByRole("button", { name: "Guardar cobro" }));

    await waitFor(() => expect(onSaved).toHaveBeenCalledWith("sent"));
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toContain(`/portal/trips/${TRIP}/stops/${STOP}/collection-tasks/task-1/collections`);
    expect((init.headers as Record<string, string>)["Idempotency-Key"]).toMatch(/^[0-9a-f-]{36}$/);
    const body = init.body as FormData;
    expect(body.get("method")).toBe("CASH");
    expect(body.get("amount")).toBe("250");
    expect(body.get("currency")).toBe("PEN");
    expect(body.get("collectedAt")).toMatch(/^\d{4}-\d{2}-\d{2}T/);
  });
});

describe("las reglas de la tarea", () => {
  it("se ve como un cobro sin crédito, con lo ya cobrado = importe − lo que falta", () => {
    expect(taskAsCashOnDelivery({ ...TASK, acceptedMethods: ["CASH", "CREDIT"] })).toMatchObject({
      amount: 350, paid: 100, onCredit: 0, remaining: 250, acceptedMethods: ["CASH"],
    });
  });

  it("un medio no aceptado o un importe sobre lo que falta no pasan", () => {
    const values = { method: "CHECK" as const, amount: "10", reference: "", voucher: null };
    expect(validateTaskCollection(values, TASK).method).toBe("Este documento no acepta ese medio de pago.");
    expect(validateTaskCollection({ ...values, method: "CASH", amount: "250.01" }, TASK).amount).toBeDefined();
    expect(validateTaskCollection({ ...values, method: "CASH", amount: "250" }, TASK)).toEqual({});
  });
});

describe("cobrar tras una entrega fallida (collectOnFailedDelivery)", () => {
  const COD: PortalCashOnDelivery = {
    currency: "PEN", amount: 150, acceptedMethods: ["CASH"], paid: 0, onCredit: 0, remaining: 150, collections: [],
  };
  const ORDER: ShownOrder = {
    orderId: "44444444-4444-4444-8444-444444444444", orderNumber: "TO-00000042", customerName: "Bodega San Martín",
    assignedWeightKg: 100, assignedVolumeM3: 1, assignedPallets: 1, delivery: null, cashOnDelivery: COD,
    pendingSync: false, syncFailed: false,
  };

  it("la regla: entregado y parcial siempre; fallido solo si la empresa lo permite; rechazado nunca", () => {
    expect(takesCollection("DELIVERED")).toBe(true);
    expect(takesCollection("PARTIAL", COD)).toBe(true);
    expect(takesCollection("FAILED", COD)).toBe(false);
    expect(takesCollection("FAILED", { collectOnFailedDelivery: true })).toBe(true);
    expect(takesCollection("REJECTED", { collectOnFailedDelivery: true })).toBe(false);
    expect(takesCollection("NOT_ATTEMPTED", { collectOnFailedDelivery: true })).toBe(false);
    expect(takesCollection(null, { collectOnFailedDelivery: true })).toBe(false);
  });

  function delivery(cod: PortalCashOnDelivery) {
    return wrap(
      <PortalDeliveryDrawer companyId={COMPANY} tripId={TRIP} shipmentNumber="SH-0042" stopId={STOP}
        stopLabel="Parada 1" order={{ ...ORDER, cashOnDelivery: cod }} evidenceEnabled onClose={() => {}} />,
    );
  }

  it("sin el permiso de la empresa, una entrega fallida no ofrece cobro", async () => {
    delivery(COD);
    await userEvent.click(screen.getByRole("button", { name: /^No se pudo entregar/ }));
    expect(screen.queryByText("Por cobrar")).not.toBeInTheDocument();
  });

  it("con el permiso, la entrega fallida ofrece el cobro apagado y lo lleva si se enciende", async () => {
    vi.spyOn(navigator, "onLine", "get").mockReturnValue(false);
    delivery({ ...COD, collectOnFailedDelivery: true });
    await userEvent.click(screen.getByRole("button", { name: /^No se pudo entregar/ }));
    const toggle = screen.getByLabelText("Registrar el cobro con la entrega");
    expect(toggle).not.toBeChecked();
    expect(screen.getByText(/La entrega falló, pero el cliente puede pagar igual/)).toBeInTheDocument();
    await userEvent.click(toggle);
    expect(screen.getByLabelText("Importe cobrado (PEN)")).toHaveValue("150.00");
    await userEvent.type(screen.getByRole("textbox", { name: /Qué pasó \(obligatorio\)/ }), "Cliente ausente, pagó el vecino");
    await userEvent.click(screen.getByRole("button", { name: "Guardar sin conexión" }));

    await waitFor(() => expect(store.outbox.size).toBe(1));
    const [entry] = [...store.outbox.values()] as ExecutionOutboxEntry[];
    expect(entry.action).toMatchObject({
      type: "DELIVERY", input: { result: "FAILED", collection: { method: "CASH", amount: 150, currency: "PEN" } },
    });
  });
});
