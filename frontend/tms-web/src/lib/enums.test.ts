import { describe, expect, it } from "vitest";
import { enumLabel, enumOptions } from "./enums";
import { EN } from "./i18n.en";

describe("enumLabel", () => {
  it("nombra las retenciones que pone el almacén (V61)", () => {
    expect(enumLabel("holdReasonCode", "WAREHOUSE_CANCELLED")).toBe("El almacén anuló su pedido");
    expect(enumLabel("holdReasonCode", "WAREHOUSE_SHORT_CLOSED")).toBe("El almacén cerró el pedido con saldo");
  });

  it("deja tal cual un código que no conoce", () => {
    expect(enumLabel("holdReasonCode", "CREDIT_LIMIT")).toBe("CREDIT_LIMIT");
    expect(enumLabel("holdReasonCode", null)).toBe("-");
  });

  // Que no falte ninguna lo exige el compilador (`satisfies` en `enums.ts`); la traducción no tiene tipo.
  it.each(["auditAction", "auditAggregateType"] as const)("%s tiene cada etiqueta traducida al inglés", (group) => {
    for (const { value, label } of enumOptions(group)) {
      expect(EN[label], value).toBeTruthy();
    }
  });
});
