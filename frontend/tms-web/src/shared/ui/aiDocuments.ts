import type {
  AiAvailability, CrossCheck, CrossCheckStatus, DocumentExtractionView, ReadableDocumentType,
} from "../api/intelligenceApi";
import { t } from "../../lib/i18n";

//
// Los textos de IA-2 (lector de documentos) e IA-5 (direcciones). Puros, para probarlos sin
// pantalla. Los cruces los decide el servidor con reglas; aquí solo se dicen en español.
//

/** Las etiquetas de los campos que el lector devuelve. */
const FIELD_LABEL: Record<string, string> = {
  issuerTaxId: "RUC del emisor",
  issuerName: "Emisor",
  documentKind: "Tipo de comprobante",
  documentNumber: "Número",
  issueDate: "Fecha de emisión",
  currency: "Moneda",
  subtotalAmount: "Subtotal",
  taxLabel: "Impuesto",
  taxRate: "Tasa de impuesto (%)",
  taxAmount: "Importe del impuesto",
  totalAmount: "Total",
  detractionMentioned: "Menciona detracción",
  detractionRate: "Detracción (%)",
  detractionAmount: "Importe de la detracción",
  retentionMentioned: "Menciona retención",
  retentionAmount: "Importe de la retención",
  referencedDocumentNumber: "Comprobante que corrige",
  fiscalCountry: "País",
  fiscalDocumentCode: "Código del comprobante",
  authorizationNumber: "Clave de acceso / autorización",
  transportStartDate: "Inicio del traslado",
  transportEndDate: "Fin del traslado",
  carrierTaxId: "RUC del transportista",
  carrierName: "Transportista",
  vehiclePlate: "Placa",
  originAddress: "Punto de partida",
  destinationAddress: "Punto de llegada",
  recipientName: "Destinatario",
  recipientTaxId: "Identificación del destinatario",
  transferReason: "Motivo del traslado",
  signed: "Firmado",
  stamped: "Sellado",
  receiverName: "Recibido por",
  receivedDate: "Fecha de recepción",
  receivedTime: "Hora de recepción",
  receiverRemarks: "Observaciones del receptor",
};

export function fieldLabel(field: string | null): string {
  if (!field) return "";
  const line = /^lines\[(\d+)\]$/.exec(field);
  if (line) return t("Línea {{n}}", { n: Number(line[1]) + 1 });
  return t(FIELD_LABEL[field] ?? field);
}

/** Un valor leído tal como se enseña: los sí/no en palabras. */
export function displayValue(value: string): string {
  if (value === "true") return t("Sí");
  if (value === "false") return t("No");
  return value;
}

export const DOCUMENT_TYPE_LABEL: Record<ReadableDocumentType, string> = {
  INVOICE: "Factura del transportista",
  REMISSION_GUIDE: "Guía de remisión",
  SIGNED_CARGO: "Cargo firmado",
};

export type ConfidenceLevel = "high" | "medium" | "low";

export function confidenceLevel(confidence: number): ConfidenceLevel {
  if (confidence >= 0.85) return "high";
  if (confidence >= 0.6) return "medium";
  return "low";
}

/** Gravedad con la que se pinta un cruce. */
export function crossCheckSeverity(status: CrossCheckStatus): "success" | "warning" | "error" | "info" {
  switch (status) {
    case "MATCH": return "success";
    case "MISMATCH": return "warning";
    case "INVALID": return "error";
    case "NOT_FOUND": return "warning";
    default: return "info";
  }
}

/** Primero lo que hay que mirar: inválido, discrepante, sin registro, informativo, y lo que cuadra. */
export function sortCrossChecks(checks: CrossCheck[]): CrossCheck[] {
  const order: Record<CrossCheckStatus, number> = { INVALID: 0, MISMATCH: 1, NOT_FOUND: 2, INFO: 3, MATCH: 4 };
  return [...checks].sort((a, b) => order[a.status] - order[b.status]);
}

const REGISTERED_LABEL: Record<string, string> = {
  REGISTERED_ACCESS_KEY: "La clave de acceso",
  REGISTERED_PLATE: "La placa",
  REGISTERED_CARRIER: "El RUC del transportista",
  REGISTERED_ISSUER: "El RUC del emisor",
  REGISTERED_ISSUE_DATE: "La fecha de emisión",
  REGISTERED_TRANSPORT_START: "La fecha de inicio del traslado",
};

/** La frase de un cruce, en español, con los valores del documento y de TMS. */
export function crossCheckMessage(check: CrossCheck): string {
  const doc = check.documentValue ?? "";
  const tms = check.tmsValue ?? "";
  const ok = check.status === "MATCH";
  const line = /^lines\[(\d+)\]$/.exec(check.field ?? "");
  const n = line ? Number(line[1]) + 1 : 0;
  switch (check.code) {
    case "TAX_ID_CHECK_DIGIT":
      return ok
        ? t("{{field}} {{doc}}: dígito verificador válido.", { field: fieldLabel(check.field), doc })
        : t("{{field}} {{doc}} no es válido: el dígito verificador no coincide.", { field: fieldLabel(check.field), doc });
    case "ISSUER_CARRIER":
      return ok
        ? t("El RUC {{doc}} es del transportista {{tms}}.", { doc, tms })
        : t("Ningún transportista registrado tiene el RUC {{doc}}.", { doc });
    case "ISSUER_VS_SELECTED_CARRIER":
      return ok
        ? t("El RUC del documento es el del transportista elegido.")
        : t("El RUC del documento ({{doc}}) no es el del transportista elegido ({{tms}}).", { doc, tms });
    case "DOCUMENT_NUMBER_FORMAT":
      return ok
        ? t("El número {{doc}} tiene el formato del país.", { doc })
        : t("El número {{doc}} no tiene el formato del país (p. ej. {{tms}}).", { doc, tms });
    case "BREAKDOWN_ADDS_UP":
      return ok
        ? t("Subtotal más impuesto da el total ({{doc}}).", { doc })
        : t("El total del documento ({{doc}}) no es subtotal más impuesto ({{tms}}).", { doc, tms });
    case "VAT_RATE_ALLOWED":
      return ok
        ? t("La tasa de {{doc}} % está admitida por el régimen fiscal.", { doc })
        : t("La tasa de {{doc}} % no es una de las admitidas por el régimen fiscal ({{tms}}).", { doc, tms });
    case "DETRACTION_MENTIONED":
      return doc
        ? t("El documento menciona detracción (SPOT): {{doc}}. TMS la calculará al registrar.", { doc })
        : t("El documento menciona detracción (SPOT). TMS la calculará al registrar.");
    case "RETENTION_MENTIONED":
      return doc
        ? t("El documento menciona una retención: {{doc}}.", { doc })
        : t("El documento menciona una retención.");
    case "SHIPMENT_FOUND":
      return ok
        ? t("Línea {{n}}: el envío {{tms}} existe en TMS.", { n, tms })
        : t("Línea {{n}}: no hay ningún envío {{doc}} en TMS.", { n, doc });
    case "SHIPMENT_CARRIER":
      return t("Línea {{n}}: el envío {{doc}} es de otro transportista ({{tms}}).", { n, doc, tms });
    case "LINES_SUM":
      return t("Las líneas suman {{tms}} y el subtotal es {{doc}}.", { doc, tms });
    case "SHAPE_RULE":
      return t("{{field}}: no tiene la forma que exige el país.", { field: fieldLabel(check.field) });
    case "ACCESS_KEY_CHECK_DIGIT":
      return ok
        ? t("La clave de acceso tiene un dígito verificador válido.")
        : t("La clave de acceso está mal leída o mal escrita: el dígito verificador no coincide.");
    case "ACCESS_KEY_DOCUMENT_CODE":
      return ok
        ? t("La clave de acceso es de una guía de remisión.")
        : t("La clave de acceso es de un comprobante tipo {{doc}}, no de una guía de remisión ({{tms}}).", { doc, tms });
    case "ACCESS_KEY_ISSUER":
      return ok
        ? t("El RUC del emisor coincide con la clave de acceso.")
        : t("El RUC del emisor ({{doc}}) no es el de la clave de acceso ({{tms}}).", { doc, tms });
    case "ACCESS_KEY_NUMBER":
      return ok
        ? t("El número coincide con la clave de acceso.")
        : t("El número {{doc}} no es el de la clave de acceso ({{tms}}).", { doc, tms });
    case "ACCESS_KEY_DATE":
      return ok
        ? t("La fecha de emisión coincide con la clave de acceso.")
        : t("La fecha de emisión ({{doc}}) no es la de la clave de acceso ({{tms}}).", { doc, tms });
    case "PLATE_VS_TRIP":
      return ok
        ? t("La placa {{doc}} es la del viaje.", { doc })
        : t("La placa del documento ({{doc}}) no coincide con la del viaje ({{tms}}).", { doc, tms });
    case "CARRIER_VS_TRIP":
      return ok
        ? t("El transportista del documento es el del viaje.")
        : t("El transportista del documento ({{doc}}) no es el del viaje ({{tms}}).", { doc, tms });
    case "REGISTERED_DOCUMENT":
      return ok
        ? t("El ERP registró este documento ({{tms}}).", { tms })
        : t("El ERP no registró ningún documento {{doc}} aquí.", { doc });
    case "REGISTERED_ACCESS_KEY":
    case "REGISTERED_PLATE":
    case "REGISTERED_CARRIER":
    case "REGISTERED_ISSUER":
    case "REGISTERED_ISSUE_DATE":
    case "REGISTERED_TRANSPORT_START": {
      const what = t(REGISTERED_LABEL[check.code]);
      return ok
        ? t("{{what}} coincide con la copia del ERP.", { what })
        : t("{{what}} del papel ({{doc}}) no coincide con la copia del ERP ({{tms}}).", { what, doc, tms });
    }
    case "CARGO_DOCUMENT_NUMBER":
      return ok
        ? t("El cargo es del documento {{tms}}.", { tms })
        : t("El cargo es del documento {{doc}}, no de {{tms}}.", { doc, tms });
    case "CARGO_SIGNED":
      return ok ? t("Tiene la firma del receptor.") : t("No se ve la firma del receptor.");
    case "CARGO_STAMPED":
      return ok ? t("Tiene el sello del receptor.") : t("No se ve un sello del receptor.");
    case "CARGO_DATE_FUTURE":
      return t("La fecha de recepción ({{doc}}) es posterior a hoy.", { doc });
    case "CARGO_DATE_BEFORE_DISPATCH":
      return t("La fecha de recepción ({{doc}}) es anterior al despacho ({{tms}}).", { doc, tms });
    case "CARGO_DATE_VS_REPORTED":
      return ok
        ? t("La fecha coincide con la que reportó el transportista.")
        : t("La fecha de recepción ({{doc}}) no es la que reportó el transportista ({{tms}}).", { doc, tms });
    default:
      return [check.code, doc, tms].filter(Boolean).join(" · ");
  }
}

/** Por qué no hay lectura, cuando no la hay. `null` si la hay. */
export function extractionStatusMessage(status: string): string | null {
  switch (status) {
    case "GENERATED":
      return null;
    case "INSTALLATION_DISABLED":
      return t("La asistencia IA no está activada en esta instalación.");
    case "NOT_CONFIGURED":
      return t("La asistencia IA está activada pero falta configurar el proveedor.");
    case "COMPANY_DISABLED":
      return t("La asistencia IA está desactivada para esta empresa (Configuración de la empresa).");
    case "BUDGET_EXHAUSTED":
      return t("Se agotó el cupo diario de IA de la empresa; se renueva a las 00:00 UTC.");
    case "REFUSED":
      return t("El modelo no quiso leer este documento. Complete los datos a mano.");
    default:
      return t("La IA no pudo leer el documento. Pruebe con una foto más nítida o complete los datos a mano.");
  }
}

/** El texto del botón deshabilitado: por qué no se puede usar la IA ahora. */
export function availabilityReason(availability: AiAvailability | undefined): string | null {
  switch (availability) {
    case "ENABLED":
      return null;
    case "COMPANY_DISABLED":
      return t("La IA está desactivada para esta empresa. Un administrador puede activarla en Configuración de la empresa.");
    case "NOT_CONFIGURED":
      return t("La IA está activada pero falta configurar el proveedor.");
    case "INSTALLATION_DISABLED":
      return t("La asistencia IA no está activada en esta instalación.");
    default:
      return t("Comprobando si la IA está disponible...");
  }
}

/** Cuántos cruces piden atención (inválidos y discrepancias). */
export function problemCount(view: DocumentExtractionView): number {
  return view.crossChecks.filter((check) => check.status === "INVALID" || check.status === "MISMATCH").length;
}

/** La observación propuesta al confirmar un cargo, a partir de lo leído. La persona la edita. */
export function cargoRemark(view: DocumentExtractionView): string {
  const value = (name: string) => view.fields[name]?.value ?? null;
  const parts: string[] = [];
  const signed = value("signed");
  const stamped = value("stamped");
  if (signed) parts.push(signed === "true" ? t("firmado") : t("sin firma visible"));
  if (stamped) parts.push(stamped === "true" ? t("con sello") : t("sin sello"));
  if (value("receiverName")) parts.push(t("recibió {{name}}", { name: value("receiverName") }));
  if (value("receivedDate")) {
    parts.push(t("el {{date}}{{time}}", {
      date: value("receivedDate"), time: value("receivedTime") ? ` ${value("receivedTime")}` : "",
    }));
  }
  if (value("receiverRemarks")) parts.push(t("obs.: {{text}}", { text: value("receiverRemarks") }));
  const text = `${t("Cargo leído con IA")}: ${parts.join(", ")}`;
  return text.length > 500 ? text.slice(0, 500) : text;
}
