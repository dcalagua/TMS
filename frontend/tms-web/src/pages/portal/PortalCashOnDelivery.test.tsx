import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { buildCollectionFormData, buildDeliveryFormData, type PortalCashOnDelivery } from "../../shared/api/portalApi";
import { emulatePhoneViewport } from "../../test/phoneViewport";
import { createMemoryStore } from "./offline/memoryStore";
import { applyOutboxOverlay, type ShownOrder } from "./offline/overlay";
import { PortalOfflineProvider } from "./offline/PortalOfflineProvider";
import type { ExecutionOutboxEntry } from "./offline/types";
import { PortalCollectionDrawer } from "./PortalCollectionDrawer";
import { PortalDeliveryDrawer } from "./PortalDeliveryDrawer";
import { validateCollection } from "./portalCollection";

/**
 * Cobro contra entrega en el portal (V93, ADR-041), en un teléfono de 390 px: el paso «Cobro» viaja en
 * el mismo multipart que la entrega (una sola entrada en la cola sin señal), «Registrar cobro» va por la
 * misma cola con su propia clave, y las reglas del servidor se comprueban antes de encolar nada.
 */

const COMPANY = "11111111-1111-4111-8111-111111111111";
const TRIP = "22222222-2222-4222-8222-222222222222";
const STOP = "33333333-3333-4333-8333-333333333333";
const USER = "u-1";

const COD: PortalCashOnDelivery = {
  currency: "PEN", amount: 150, acceptedMethods: ["CASH", "YAPE_PLIN"], paid: 0, onCredit: 0, remaining: 150,
  collections: [],
};

const ORDER: ShownOrder = {
  orderId: "44444444-4444-4444-8444-444444444444", orderNumber: "TO-00000042", customerName: "Bodega San Martín",
  assignedWeightKg: 100, assignedVolumeM3: 1, assignedPallets: 1, delivery: null, cashOnDelivery: COD,
  pendingSync: false, syncFailed: false,
};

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

describe("el paso «Cobro» de la entrega", () => {
  it("sin señal, la entrega y el cobro quedan en UNA entrada de la cola, con su clave", async () => {
    vi.spyOn(navigator, "onLine", "get").mockReturnValue(false);
    const onSaved = vi.fn();
    wrap(
      <PortalDeliveryDrawer companyId={COMPANY} tripId={TRIP} shipmentNumber="SH-0042" stopId={STOP}
        stopLabel="Parada 1" order={ORDER} evidenceEnabled onClose={() => {}} onSaved={onSaved} />,
    );

    expect(screen.queryByText("Por cobrar")).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Entregado completo" }));
    expect(screen.getByText("Por cobrar")).toBeInTheDocument();
    expect(screen.getByLabelText("Importe cobrado (PEN)")).toHaveValue("150.00");
    // Solo los medios que el pedido acepta.
    expect(screen.getByRole("button", { name: "Efectivo" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Cheque" })).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Yape/Plin" }));
    await userEvent.type(screen.getByLabelText("N.º de operación (opcional)"), "OP-778");
    await userEvent.click(screen.getByRole("button", { name: "Guardar sin conexión" }));

    await waitFor(() => expect(onSaved).toHaveBeenCalledWith("queued"));
    expect(fetchMock).not.toHaveBeenCalled();
    expect(store.outbox.size).toBe(1);
    const [entry] = [...store.outbox.values()] as ExecutionOutboxEntry[];
    expect(entry.idempotencyKey).toMatch(/^[0-9a-f-]{36}$/);
    expect(entry.action).toMatchObject({
      type: "DELIVERY", orderId: ORDER.orderId,
      input: { result: "DELIVERED", collection: { method: "YAPE_PLIN", amount: 150, currency: "PEN", reference: "OP-778" } },
    });
  });

  it("no deja cobrar más de lo que pide el pedido, y no encola nada", async () => {
    vi.spyOn(navigator, "onLine", "get").mockReturnValue(false);
    wrap(
      <PortalDeliveryDrawer companyId={COMPANY} tripId={TRIP} shipmentNumber="SH-0042" stopId={STOP}
        stopLabel="Parada 1" order={ORDER} evidenceEnabled onClose={() => {}} />,
    );
    await userEvent.click(screen.getByRole("button", { name: "Entregado completo" }));
    const amount = screen.getByLabelText("Importe cobrado (PEN)");
    await userEvent.clear(amount);
    await userEvent.type(amount, "160");
    await userEvent.click(screen.getByRole("button", { name: "Guardar sin conexión" }));

    expect(await screen.findByText("No se puede cobrar más de lo que pide el pedido. El vuelto no es un cobro.")).toBeInTheDocument();
    expect(store.outbox.size).toBe(0);
  });

  it("apagando «Registrar el cobro» la entrega sale sin cobro", async () => {
    vi.spyOn(navigator, "onLine", "get").mockReturnValue(false);
    wrap(
      <PortalDeliveryDrawer companyId={COMPANY} tripId={TRIP} shipmentNumber="SH-0042" stopId={STOP}
        stopLabel="Parada 1" order={ORDER} evidenceEnabled onClose={() => {}} />,
    );
    await userEvent.click(screen.getByRole("button", { name: "Entregado completo" }));
    await userEvent.click(screen.getByLabelText("Registrar el cobro con la entrega"));
    await userEvent.click(screen.getByRole("button", { name: "Guardar sin conexión" }));
    await waitFor(() => expect(store.outbox.size).toBe(1));
    const [entry] = [...store.outbox.values()] as ExecutionOutboxEntry[];
    expect(entry.action).toMatchObject({ type: "DELIVERY", input: { collection: null } });
  });

  it("un pedido rechazado no ofrece cobro", async () => {
    wrap(
      <PortalDeliveryDrawer companyId={COMPANY} tripId={TRIP} shipmentNumber="SH-0042" stopId={STOP}
        stopLabel="Parada 1" order={ORDER} evidenceEnabled onClose={() => {}} />,
    );
    await userEvent.click(screen.getByRole("button", { name: "Rechazado por el cliente" }));
    expect(screen.queryByText("Por cobrar")).not.toBeInTheDocument();
  });
});

describe("«Registrar cobro» de un pedido ya entregado", () => {
  const DELIVERED: ShownOrder & { cashOnDelivery: PortalCashOnDelivery } = {
    ...ORDER,
    cashOnDelivery: { ...COD, paid: 100, remaining: 50 },
    delivery: {
      id: "d-1", result: "DELIVERED", deliveredAt: "2026-11-30T15:00:00Z", receiverName: null, receiverDocument: null,
      notes: null, source: "CARRIER_PORTAL", recordedAt: "2026-11-30T15:00:00Z", evidenceCount: 0,
      refusedWeightKg: null, refusedVolumeM3: null, refusedPallets: null,
    },
  };

  it("sin señal queda en la cola como COLLECT, con lo que falta y su propia clave", async () => {
    vi.spyOn(navigator, "onLine", "get").mockReturnValue(false);
    const onSaved = vi.fn();
    wrap(
      <PortalCollectionDrawer companyId={COMPANY} tripId={TRIP} shipmentNumber="SH-0042" stopId={STOP}
        stopLabel="Parada 1" order={DELIVERED} evidenceEnabled onClose={() => {}} onSaved={onSaved} />,
    );

    expect(screen.getByRole("dialog", { name: "Registrar cobro del pedido TO-00000042" })
      .closest(".MuiDrawer-root")?.className).toContain("MuiDrawer-anchorBottom");
    expect(screen.getByLabelText("Importe cobrado (PEN)")).toHaveValue("50.00");
    await userEvent.click(screen.getByRole("button", { name: "Guardar cobro sin conexión" }));

    await waitFor(() => expect(onSaved).toHaveBeenCalledWith("queued"));
    const [entry] = [...store.outbox.values()] as ExecutionOutboxEntry[];
    expect(entry.idempotencyKey).toMatch(/^[0-9a-f-]{36}$/);
    expect(entry.action).toMatchObject({
      type: "COLLECT", stopId: STOP, orderId: ORDER.orderId, input: { method: "CASH", amount: 50, currency: "PEN" },
    });

    // Mientras espera, el pedido ya se ve cobrado y pendiente de sincronizar.
    const shown = applyOutboxOverlay({
      trip: { tripId: TRIP, status: "IN_TRANSIT" }, evidenceEnabled: true, incidents: [],
      stops: [{ stopId: STOP, documents: [], orders: [DELIVERED] }],
    } as never, [entry]);
    const order = shown.stops[0].orders[0];
    expect(order.pendingSync).toBe(true);
    expect(order.cashOnDelivery).toMatchObject({ paid: 150, remaining: 0 });
  });

  it("con señal envía el multipart a /collections con su Idempotency-Key", async () => {
    fetchMock.mockResolvedValue(new Response(JSON.stringify({
      trip: { tripId: TRIP, shipmentNumber: "SH-0042", status: "IN_TRANSIT" }, evidenceEnabled: true, stops: [], incidents: [],
    }), { status: 200, headers: { "content-type": "application/json" } }));
    const onSaved = vi.fn();
    wrap(
      <PortalCollectionDrawer companyId={COMPANY} tripId={TRIP} shipmentNumber="SH-0042" stopId={STOP}
        stopLabel="Parada 1" order={DELIVERED} evidenceEnabled onClose={() => {}} onSaved={onSaved} />,
    );
    await userEvent.click(screen.getByRole("button", { name: "Guardar cobro" }));
    await waitFor(() => expect(onSaved).toHaveBeenCalledWith("sent"));
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toContain(`/portal/trips/${TRIP}/stops/${STOP}/orders/${ORDER.orderId}/collections`);
    expect((init.headers as Record<string, string>)["Idempotency-Key"]).toMatch(/^[0-9a-f-]{36}$/);
    const body = init.body as FormData;
    expect(body.get("method")).toBe("CASH");
    expect(body.get("amount")).toBe("50");
    expect(body.get("currency")).toBe("PEN");
  });
});

describe("el contrato del multipart (CARRIER_APP_API_V1)", () => {
  const voucher = new File([new Uint8Array([1, 2, 3])], "voucher.jpg", { type: "image/jpeg" });

  it("la entrega lleva el cobro y el voucher con sus nombres de campo", () => {
    const form = buildDeliveryFormData({
      result: "DELIVERED", photos: [],
      collection: { method: "TRANSFER", amount: 80.5, currency: "PEN", reference: "OP-1", voucher },
    });
    expect(form.get("collectionMethod")).toBe("TRANSFER");
    expect(form.get("collectionAmount")).toBe("80.5");
    expect(form.get("collectionCurrency")).toBe("PEN");
    expect(form.get("collectionReference")).toBe("OP-1");
    expect((form.get("voucher") as File).name).toBe("voucher.jpg");
  });

  it("el cobro suelto lleva método, importe y voucher", () => {
    const form = buildCollectionFormData({ method: "CASH", amount: 20, collectedAt: "2026-11-30T15:00:00Z", voucher });
    expect(form.get("method")).toBe("CASH");
    expect(form.get("amount")).toBe("20");
    expect(form.get("collectedAt")).toBe("2026-11-30T15:00:00Z");
    expect(form.get("voucher")).toBeInstanceOf(File);
  });

  it("las reglas: medio aceptado, importe > 0 con dos decimales, sin pasarse", () => {
    const values = { method: "CHECK" as const, amount: "10", reference: "", voucher: null };
    expect(validateCollection(values, COD).method).toBe("Este pedido no acepta ese medio de pago.");
    expect(validateCollection({ ...values, method: "CASH", amount: "10.123" }, COD).amount).toBeDefined();
    expect(validateCollection({ ...values, method: "CASH", amount: "0" }, COD).amount).toBeDefined();
    expect(validateCollection({ ...values, method: "CASH", amount: "150,00" }, COD)).toEqual({});
    expect(validateCollection({ ...values, method: "CASH", amount: "0.1" }, { ...COD, paid: 149.9 })).toEqual({});
  });
});
