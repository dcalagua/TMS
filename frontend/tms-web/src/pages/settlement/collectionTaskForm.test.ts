import { describe, expect, it } from "vitest";
import { initialTaskForm, toTaskRequest, validateTaskForm } from "./collectionTaskForm";

describe("el formulario de una tarea de cobro (V98)", () => {
  const filled = {
    ...initialTaskForm(null),
    destination: { id: "dest-1", code: "TDA-01", name: "Bodega" },
    customerName: "  Rosa  ", documentNumber: " F001-1 ", amount: "99,9", currency: "pen", notes: "  ",
  };

  it("una tarea nueva acepta los cuatro medios, nunca crédito", () => {
    expect(initialTaskForm(null).acceptedMethods).toEqual(["CASH", "TRANSFER", "YAPE_PLIN", "CHECK"]);
  });

  it("pide destino, cliente, número, importe y al menos un medio", () => {
    const errors = validateTaskForm({ ...initialTaskForm(null), acceptedMethods: [] });
    expect(Object.keys(errors).sort()).toEqual(["acceptedMethods", "amount", "customerName", "destination", "documentNumber"]);
  });

  it("el vencimiento no puede ser anterior a «Cobrar desde»", () => {
    expect(validateTaskForm({ ...filled, collectFrom: "2026-12-10", dueDate: "2026-12-01" }).dueDate).toBeDefined();
    expect(validateTaskForm({ ...filled, collectFrom: "2026-12-10", dueDate: "2026-12-10" })).toEqual({});
  });

  it("el cuerpo recorta, pasa la moneda a mayúsculas y no manda texto vacío", () => {
    expect(toTaskRequest(filled)).toEqual({
      destinationId: "dest-1", customerName: "Rosa", documentType: "INVOICE", documentNumber: "F001-1", currency: "PEN",
      amount: 99.9, acceptedMethods: ["CASH", "TRANSFER", "YAPE_PLIN", "CHECK"], dueDate: null, collectFrom: null, notes: null,
    });
  });
});
