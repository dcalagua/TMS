import { describe, expect, it } from "vitest";
import type { ColumnMapping, TargetField } from "../../../shared/api/smartImportApi";
import {
  aiStatusMessage, canSelect, chunk, issueMessage, mappingIssueMessage, mappingKey, selectableByDefault,
  transformsFor, updateMapping,
} from "./smartImportModel";

function field(partial: Partial<TargetField>): TargetField {
  return { key: "x", kind: "TEXT", required: false, maxLength: 0, unit: null, allowedValues: [], generated: false, hint: "", ...partial };
}

const LINE: ColumnMapping = {
  field: "name", column: "Nombre", transform: "TITLE_CASE", constant: null, confidence: "HIGH", source: "AI", reason: "Nombre",
};

describe("modelo de la importación inteligente", () => {
  it("ofrece solo las transformaciones que caben en el campo, como el backend", () => {
    expect(transformsFor(field({ kind: "DECIMAL", unit: "KG" }))).toEqual(["NONE", "TONNES_TO_KG", "GRAMS_TO_KG"]);
    expect(transformsFor(field({ kind: "DECIMAL", unit: "M3" }))).toEqual(["NONE", "LITRES_TO_M3", "CM3_TO_M3"]);
    expect(transformsFor(field({ kind: "TIME" }))).toEqual(["NONE", "RANGE_START", "RANGE_END"]);
    expect(transformsFor(field({ kind: "LATITUDE" }))).toEqual(["NONE", "LATLNG_LAT"]);
    expect(transformsFor(field({ kind: "TEXT" }))).toContain("DISTRICT");
    expect(transformsFor(field({ kind: "CODE" }))).not.toContain("DISTRICT");
  });

  it("una edición de la persona pasa a ser manual, sin la confianza de la IA", () => {
    const edited = updateMapping([LINE], "name", { column: "Razón social" });
    expect(edited).toEqual([{ ...LINE, column: "Razón social", transform: "NONE", source: "MANUAL", confidence: null, reason: null }]);
    expect(updateMapping(edited, "name", { column: null })).toEqual([]);
    expect(updateMapping([], "type", { constant: "CUSTOMER" })[0]).toMatchObject({ field: "type", constant: "CUSTOMER", source: "MANUAL" });
    expect(mappingKey([LINE])).not.toEqual(mappingKey(edited));
  });

  it("dice cada problema en español con el nombre del campo", () => {
    expect(issueMessage({ field: "windowStart", severity: "ERROR", code: "INVALID_RANGE", message: "'todo el día'" }))
      .toBe("Ventana desde: ventana ilegible ('todo el día'); se espera «08:00-12:00».");
    expect(issueMessage({ field: "vehicleTypeCode", severity: "ERROR", code: "UNKNOWN_REFERENCE", message: "C9" }))
      .toBe("Código de tipo de vehículo: «C9» no existe en sus maestros.");
    expect(issueMessage({ field: "code", severity: "ERROR", code: "DUPLICATE_IN_FILE", message: "row 4" }))
      .toBe("Código: repetido en el archivo (fila 4).");
    expect(issueMessage({ field: "externalReference", severity: "INFO", code: "AUTO_CODE", message: "IMP-1" }, "ORDERS"))
      .toBe("Sin código en el archivo: se usará IMP-1.");
    expect(mappingIssueMessage({ field: "name", column: null, severity: "ERROR", code: "REQUIRED_FIELD_UNMAPPED", message: "" }))
      .toBe("«Nombre» es obligatorio: elija una columna o un valor fijo.");
    expect(aiStatusMessage("GENERATED")).toBeNull();
    expect(aiStatusMessage("COMPANY_DISABLED")).toMatch(/desactivada para esta empresa/);
  });

  it("selecciona por defecto lo válido y lo que solo advierte; errores y duplicados no se importan", () => {
    const row = (status: "VALID" | "WARNING" | "ERROR" | "DUPLICATE") =>
      ({ rowNumber: 2, status, values: {}, issues: [], duplicate: null, geocode: null });
    expect(selectableByDefault(row("VALID"))).toBe(true);
    expect(selectableByDefault(row("WARNING"))).toBe(true);
    expect(canSelect(row("ERROR"))).toBe(false);
    expect(canSelect(row("DUPLICATE"))).toBe(false);
    expect(chunk([1, 2, 3, 4, 5], 2)).toEqual([[1, 2], [3, 4], [5]]);
  });
});
