import type { AiConfidence, DraftIssue, MasterMatch, OrderDraft } from "../../shared/api/intelligenceApi";
import type { OrderPriority, OrderRequest } from "../../shared/api/ordersApi";
import { t } from "../../lib/i18n";

/**
 * El borrador tal como lo edita la persona en «Crear pedidos con IA». Lo que llegó del servidor
 * (resolución de maestros, confianza, avisos) se conserva para pintarlo; lo que la persona puede
 * cambiar se guarda como texto de formulario y se valida aquí antes de enviarlo por el `POST
 * /orders` de siempre, que es quien decide de verdad.
 */
export interface EditableLine {
  key: string;
  material: MasterMatch;
  materialCode: string;
  materialDescription: string;
  quantity: string;
  uom: string;
  confidence: AiConfidence;
}

export interface EditableDraft {
  key: string;
  include: boolean;
  origin: MasterMatch;
  destination: MasterMatch;
  originId: string | null;
  originLabel: string | null;
  destinationId: string | null;
  destinationLabel: string | null;
  customerName: string;
  customerReference: string;
  serviceDate: string;
  priority: OrderPriority;
  windowStart: string;
  windowEnd: string;
  declaredWeightKg: number | null;
  declaredPallets: number | null;
  lines: EditableLine[];
  confidence: Record<string, AiConfidence>;
  /** Los avisos del servidor que no se arreglan editando (material fuera del maestro, fecha pasada). */
  warnings: DraftIssue[];
  sourceExcerpt: string | null;
}

export interface DraftProblem {
  field: string;
  message: string;
}

const label = (match: MasterMatch) => (match.code ? `${match.code} · ${match.name ?? ""}`.trim() : null);

export function toEditable(draft: OrderDraft): EditableDraft {
  return {
    key: `draft-${draft.index}`,
    include: true,
    origin: draft.origin,
    destination: draft.destination,
    originId: draft.origin.status === "RESOLVED" ? draft.origin.id : null,
    originLabel: draft.origin.status === "RESOLVED" ? label(draft.origin) : null,
    destinationId: draft.destination.status === "RESOLVED" ? draft.destination.id : null,
    destinationLabel: draft.destination.status === "RESOLVED" ? label(draft.destination) : null,
    customerName: draft.customerName ?? "",
    customerReference: draft.customerReference ?? "",
    serviceDate: draft.serviceDate ?? "",
    priority: draft.priority,
    windowStart: draft.windowStart?.slice(0, 5) ?? "",
    windowEnd: draft.windowEnd?.slice(0, 5) ?? "",
    declaredWeightKg: draft.declaredWeightKg,
    declaredPallets: draft.declaredPallets,
    lines: draft.lines.map((line) => ({
      key: `draft-${draft.index}-line-${line.lineNumber}`,
      material: line.material,
      materialCode: line.materialCode ?? "",
      materialDescription: line.materialDescription ?? "",
      quantity: line.quantity === null ? "" : String(line.quantity),
      uom: line.uom ?? "",
      confidence: line.confidence,
    })),
    confidence: draft.confidence,
    warnings: draft.issues.filter((issue) => issue.severity === "WARNING"),
    sourceExcerpt: draft.sourceExcerpt,
  };
}

/** "1,5" y "1.5" valen igual; cualquier otra cosa no es un número. */
export function parseQuantity(raw: string): number | null {
  const value = raw.trim().replace(",", ".");
  if (value === "" || !/^\d+(\.\d+)?$/.test(value)) return null;
  return Number(value);
}

/** Lo que impide crear el pedido, campo por campo. Vacío: se puede crear tal cual. */
export function draftProblems(draft: EditableDraft): DraftProblem[] {
  const problems: DraftProblem[] = [];
  if (!draft.originId) problems.push({ field: "origin", message: t("Elige el origen.") });
  if (!draft.destinationId) problems.push({ field: "destination", message: t("Elige el destino.") });
  if (!/^\d{4}-\d{2}-\d{2}$/.test(draft.serviceDate)) {
    problems.push({ field: "serviceDate", message: t("Indica la fecha de servicio.") });
  }
  const hasStart = draft.windowStart !== "";
  const hasEnd = draft.windowEnd !== "";
  if (hasStart !== hasEnd) {
    problems.push({ field: "window", message: t("La ventana necesita inicio y fin.") });
  } else if (hasStart && draft.windowStart >= draft.windowEnd) {
    problems.push({ field: "window", message: t("El inicio de la ventana debe ser anterior al fin.") });
  }
  draft.lines.forEach((line, index) => {
    const n = index + 1;
    if (line.materialCode.trim() === "") {
      problems.push({ field: `lines[${index}].materialCode`, message: t("Línea {{n}}: falta el código de material.", { n }) });
    }
    const quantity = parseQuantity(line.quantity);
    if (quantity === null || quantity <= 0) {
      problems.push({ field: `lines[${index}].quantity`, message: t("Línea {{n}}: la cantidad debe ser mayor que cero.", { n }) });
    }
    if (line.uom.trim() === "") {
      problems.push({ field: `lines[${index}].uom`, message: t("Línea {{n}}: falta la unidad.", { n }) });
    }
  });
  return problems;
}

/** El cuerpo del `POST /orders` de siempre: el mismo que envía el formulario de pedido. */
export function toOrderRequest(draft: EditableDraft): OrderRequest {
  return {
    originId: draft.originId!,
    destinationId: draft.destinationId!,
    customerName: draft.customerName.trim() || null,
    customerReference: draft.customerReference.trim() || null,
    serviceDate: draft.serviceDate,
    priority: draft.priority,
    requestedWindowStart: draft.windowStart || null,
    requestedWindowEnd: draft.windowEnd || null,
    declaredWeightKg: draft.declaredWeightKg,
    declaredPallets: draft.declaredPallets,
    lines: draft.lines.map((line) => ({
      materialCode: line.materialCode.trim(),
      materialDescription: (line.materialDescription.trim() || line.materialCode.trim()).slice(0, 200),
      quantity: parseQuantity(line.quantity) ?? 0,
      uom: line.uom.trim().toUpperCase().slice(0, 16),
    })),
  };
}

/** Las palabras de cada aviso del servidor (`OrderDraftView.Issue.code`). */
export function issueMessage(issue: DraftIssue): string {
  switch (issue.code) {
    case "SERVICE_DATE_PAST":
      return t("La fecha de servicio ya pasó ({{date}}).", { date: issue.detail ?? "" });
    case "MATERIAL_NOT_IN_MASTER":
      return t("El material {{code}} no está en el maestro de materiales; se creará igual con ese código.", { code: issue.detail ?? "" });
    case "MATERIAL_AMBIGUOUS":
      return t("El material {{code}} se parece a varios del maestro; revisa el código.", { code: issue.detail ?? "" });
    case "PRIORITY_INVALID":
      return t("La prioridad «{{value}}» no se reconoció; queda Normal.", { value: issue.detail ?? "" });
    case "NO_LINES":
      return t("El pedido no tiene líneas ni totales declarados.");
    default:
      return t("Revisa este campo.");
  }
}

export const MATCH_TONE: Record<MasterMatch["status"], "success" | "warning" | "error"> = {
  RESOLVED: "success",
  AMBIGUOUS: "warning",
  UNKNOWN: "error",
};

export function matchLabel(match: MasterMatch): string {
  switch (match.status) {
    case "RESOLVED":
      return match.matchedBy === "CODE" ? t("Por código")
        : match.matchedBy === "ONLY_ONE" ? t("Único origen") : t("Por nombre · {{score}}%", { score: Math.round(match.score * 100) });
    case "AMBIGUOUS":
      return t("Varios posibles");
    default:
      return t("No encontrado");
  }
}
