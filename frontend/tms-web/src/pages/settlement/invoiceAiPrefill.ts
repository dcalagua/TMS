import type { DocumentExtractionView } from "../../shared/api/intelligenceApi";
import { DOCUMENT_KINDS } from "../../shared/api/settlementApi";

/** Una línea de la factura tal como la propone la lectura con IA. */
export interface PrefillLine {
  trip: { id: string; code: string; name: string } | null;
  description: string;
  quantity: string;
  unitAmount: string;
  lineAmount: string;
}

/** Lo que «Usar estos datos» escribe en «Registrar factura». Solo los campos que se leyeron. */
export interface InvoicePrefill {
  values: Partial<Record<
    "carrierId" | "documentKind" | "documentNumber" | "issuerTaxId" | "invoiceDate" | "currency"
    | "subtotalAmount" | "taxRate" | "taxAmount" | "totalAmount", string>>;
  lines: PrefillLine[];
}

const KINDS: readonly string[] = DOCUMENT_KINDS;

/**
 * Traduce la lectura (IA-2) a valores del formulario. El transportista solo se elige cuando el
 * servidor encontró uno con ese RUC y está en la lista del formulario; lo demás se copia tal cual
 * se leyó, normalizado por el servidor. La persona revisa y guarda.
 */
export function invoicePrefill(view: DocumentExtractionView, carrierIds: string[]): InvoicePrefill {
  const read = (name: string) => view.fields[name]?.value;
  const values: InvoicePrefill["values"] = {};
  if (view.suggestedCarrierId && carrierIds.includes(view.suggestedCarrierId)) {
    values.carrierId = view.suggestedCarrierId;
  }
  const kind = read("documentKind")?.toUpperCase();
  if (kind && KINDS.includes(kind)) values.documentKind = kind;
  const copy: [keyof InvoicePrefill["values"], string][] = [
    ["documentNumber", "documentNumber"], ["issuerTaxId", "issuerTaxId"], ["invoiceDate", "issueDate"],
    ["currency", "currency"], ["subtotalAmount", "subtotalAmount"], ["taxRate", "taxRate"],
    ["taxAmount", "taxAmount"], ["totalAmount", "totalAmount"],
  ];
  for (const [target, source] of copy) {
    const value = read(source);
    if (value !== undefined && !view.warnings.some((w) => w.code === "UNREADABLE_VALUE" && w.field === source)) {
      values[target] = value;
    }
  }
  const lines = view.lines
    .filter((line) => line.description || line.lineAmount !== null)
    .map((line) => ({
      trip: line.tripId ? { id: line.tripId, code: line.shipmentNumber ?? "", name: "" } : null,
      description: line.description ?? "",
      quantity: line.quantity === null ? "" : String(line.quantity),
      unitAmount: line.unitAmount === null ? "" : String(line.unitAmount),
      lineAmount: line.lineAmount === null ? "" : String(line.lineAmount),
    }));
  return { values, lines };
}
