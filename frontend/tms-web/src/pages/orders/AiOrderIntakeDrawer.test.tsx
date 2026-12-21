import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { MasterMatch, OrderDraft, OrderIntakeView } from "../../shared/api/intelligenceApi";

/**
 * IA-4 «Crear pedidos con IA»: pegar, revisar lo que leyó la IA (maestros resueltos, ambiguos en
 * ámbar, no encontrados en rojo) y crear por el `POST /orders` de siempre, solo tras confirmar.
 */

const confirmDialog = vi.fn(async () => true);
vi.mock("../../lib/ui", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/ui")>()),
  confirmDialog: (...args: unknown[]) => confirmDialog(...(args as [])),
  notifySuccess: vi.fn(),
  notifyError: vi.fn(),
}));

import { AiOrderIntakeDrawer } from "./AiOrderIntakeDrawer";
import { draftProblems, parseQuantity, toEditable, toOrderRequest } from "./aiIntakeModel";

const COMPANY = "company-1";

function match(partial: Partial<MasterMatch>): MasterMatch {
  const status = partial.status ?? "UNKNOWN";
  return {
    status, query: "", matchedBy: null, id: null, code: null, name: null, score: 0, candidates: [], ...partial,
    resolved: status === "RESOLVED",
  };
}

const ORIGIN = match({ status: "RESOLVED", matchedBy: "ONLY_ONE", id: "o-1", code: "CD-LIMA", name: "CD Lima", score: 1 });

function draft(index: number, partial: Partial<OrderDraft>): OrderDraft {
  return {
    index, origin: ORIGIN,
    destination: match({ status: "RESOLVED", matchedBy: "CODE", id: "d-1", code: "T-045", name: "TOTTUS MEGAPLAZA", score: 1, query: "T-045" }),
    customerName: "Tottus", customerReference: "OC-1", serviceDate: "2026-12-02", priority: "NORMAL",
    windowStart: "08:00:00", windowEnd: "12:00:00", declaredWeightKg: null, declaredPallets: null,
    lines: [{ lineNumber: 1, material: match({ status: "RESOLVED", matchedBy: "CODE", code: "SKU-100", name: "Cemento", score: 1 }),
      materialCode: "SKU-100", materialDescription: "Cemento", quantity: 120, uom: "CJ", confidence: "HIGH" }],
    confidence: { origin: "LOW", destination: "HIGH", customer: "MEDIUM", serviceDate: "MEDIUM", window: "HIGH", lines: "HIGH" },
    issues: [], sourceExcerpt: "Tottus Megaplaza 120 cajas", ready: true,
    ...partial,
  };
}

const VIEW: OrderIntakeView = {
  aiStatus: "GENERATED", aiModel: "scripted", aiCached: false, source: "EMAIL", readyCount: 1,
  generatedAt: "2026-11-30T15:00:00Z", warnings: ["La segunda línea no indica cantidad."],
  drafts: [
    draft(1, {}),
    draft(2, {
      destination: match({ status: "AMBIGUOUS", query: "Megaplaza", score: 0.67, candidates: [
        { id: "d-1", code: "T-045", name: "TOTTUS MEGAPLAZA", score: 0.67 },
        { id: "d-2", code: "PV-012", name: "Plaza Vea Megaplaza", score: 0.5 },
      ] }),
      customerReference: "OC-2",
      lines: [{ lineNumber: 1, material: match({ query: "pintura" }), materialCode: "PNT-1", materialDescription: "Pintura",
        quantity: null, uom: "BOL", confidence: "LOW" }],
      issues: [{ field: "lines[0].material", severity: "WARNING", code: "MATERIAL_NOT_IN_MASTER", detail: "PNT-1" }],
      ready: false,
    }),
  ],
};

let fetchMock: ReturnType<typeof vi.fn>;
let created: unknown[];

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

beforeEach(() => {
  created = [];
  confirmDialog.mockClear();
  confirmDialog.mockResolvedValue(true);
  fetchMock = vi.fn(async (input: string, init?: RequestInit) => {
    const url = String(input);
    if (url.includes("/intelligence/orders/intake")) return json(VIEW);
    if (url.includes("/orders") && init?.method === "POST") {
      created.push(JSON.parse(init.body as string));
      return json({ id: `order-${created.length}`, orderNumber: `TO-00000${created.length}` }, 201);
    }
    return json({ content: [], page: 0, size: 20, totalElements: 0 });
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
});

function intakeCalls() {
  return fetchMock.mock.calls.filter(([url]) => String(url).includes("/intelligence/orders/intake"));
}

async function pasteAndRead() {
  render(<AiOrderIntakeDrawer companyId={COMPANY} onClose={() => {}} onCreated={() => {}} />);
  await userEvent.type(screen.getByLabelText("Texto del pedido"), "Para el miércoles: Tottus Megaplaza 120 cajas");
  await userEvent.click(screen.getByRole("button", { name: "Leer con IA" }));
  return screen.findByTestId("ai-draft-1");
}

describe("crear pedidos con IA", () => {
  it("lee el texto pegado y muestra cada borrador con cómo se resolvieron sus maestros", async () => {
    const first = await pasteAndRead();

    const [, init] = intakeCalls()[0] as [string, RequestInit];
    expect(JSON.parse(init.body as string)).toEqual({ text: "Para el miércoles: Tottus Megaplaza 120 cajas", source: "EMAIL" });
    expect(within(first).getByText("Listo")).toBeInTheDocument();
    expect(within(first).getByText("Único origen")).toBeInTheDocument();
    expect(within(first).getAllByText("Por código")).toHaveLength(2); // destino y material

    const second = screen.getByTestId("ai-draft-2");
    expect(within(second).getByText("Varios posibles: elija uno")).toBeInTheDocument();
    expect(within(second).getByText("Elige el destino.")).toBeInTheDocument();
    expect(within(second).getByText("Línea 1: la cantidad debe ser mayor que cero.")).toBeInTheDocument();
    expect(within(second).getByText(/PNT-1 no está en el maestro de materiales/)).toBeInTheDocument();
    expect(screen.getByText("La segunda línea no indica cantidad.")).toBeInTheDocument();
    // Solo el primero está listo: el botón lo dice, y nada se ha creado todavía.
    expect(screen.getByRole("button", { name: "Crear 1 pedido" })).toBeEnabled();
    expect(created).toHaveLength(0);
  });

  it("el ambiguo se resuelve eligiendo un candidato, la cantidad se corrige, y se crean por POST /orders tras confirmar", async () => {
    const onCreated = vi.fn();
    render(<AiOrderIntakeDrawer companyId={COMPANY} onClose={() => {}} onCreated={onCreated} />);
    await userEvent.type(screen.getByLabelText("Texto del pedido"), "dos pedidos");
    await userEvent.click(screen.getByRole("button", { name: "Leer con IA" }));
    const second = await screen.findByTestId("ai-draft-2");

    await userEvent.click(within(second).getByLabelText("Destino"));
    await userEvent.click(await screen.findByRole("option", { name: "PV-012 · Plaza Vea Megaplaza" }));
    await userEvent.type(within(second).getByLabelText("Cantidad"), "30");
    expect(within(second).getByText("Elegido a mano")).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Crear 2 pedidos" }));

    expect(confirmDialog).toHaveBeenCalledTimes(1);
    await waitFor(() => expect(created).toHaveLength(2));
    expect(created[1]).toMatchObject({
      originId: "o-1", destinationId: "d-2", customerReference: "OC-2", serviceDate: "2026-12-02",
      lines: [{ materialCode: "PNT-1", quantity: 30, uom: "BOL" }],
    });
    expect(created[0]).toMatchObject({ requestedWindowStart: "08:00", requestedWindowEnd: "12:00" });
    expect(await screen.findByText("Creado TO-000002")).toBeInTheDocument();
    expect(onCreated).toHaveBeenCalled();
  });

  it("sin confirmar no se crea nada", async () => {
    confirmDialog.mockResolvedValue(false);
    await pasteAndRead();
    await userEvent.click(screen.getByRole("button", { name: "Crear 1 pedido" }));
    expect(confirmDialog).toHaveBeenCalled();
    expect(created).toHaveLength(0);
  });

  it("con la IA desactivada para la empresa no hay borradores y se dice por qué", async () => {
    fetchMock.mockImplementation(async () => json({ ...VIEW, aiStatus: "COMPANY_DISABLED", drafts: [], warnings: [], readyCount: 0 }));
    render(<AiOrderIntakeDrawer companyId={COMPANY} onClose={() => {}} onCreated={() => {}} />);
    await userEvent.type(screen.getByLabelText("Texto del pedido"), "algo");
    await userEvent.click(screen.getByRole("button", { name: "Leer con IA" }));

    expect(await screen.findByText(/desactivada para esta empresa/)).toBeInTheDocument();
    expect(screen.queryByTestId("ai-draft-1")).not.toBeInTheDocument();
  });

  it("el modelo de borrador valida como el formulario y envía el cuerpo de siempre", () => {
    const editable = toEditable(VIEW.drafts[1]);
    expect(draftProblems(editable).map((problem) => problem.field)).toEqual(["destination", "lines[0].quantity"]);
    const fixed = { ...editable, destinationId: "d-2", lines: [{ ...editable.lines[0], quantity: "2,5" }] };
    expect(draftProblems(fixed)).toEqual([]);
    expect(toOrderRequest(fixed).lines[0].quantity).toBe(2.5);
    expect(parseQuantity("abc")).toBeNull();
    expect(draftProblems({ ...fixed, windowStart: "12:00", windowEnd: "08:00" })[0].field).toBe("window");
  });
});
