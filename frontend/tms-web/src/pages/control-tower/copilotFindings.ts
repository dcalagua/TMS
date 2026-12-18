import type { BriefingFindingView, FindingItem, FindingSeverity } from "../../shared/api/intelligenceApi";
import { enumLabel } from "../../lib/enums";
import { t, tp } from "../../lib/i18n";
import { fmtMinutes, formatMoney } from "../../lib/locale";
import type { StatusTone } from "../../theme";

/**
 * Cómo se dice cada hallazgo del copiloto (ADR-035). El backend decide qué hay y cuánto; aquí solo
 * se le pone nombre y la acción por defecto, que es la que se ve cuando la IA no está o no respondió.
 * Fuera del componente para probarlo sin montar el panel.
 */
const FINDING_COPY: Record<string, { title: string; action: string }> = {
  STOPS_PAST_WINDOW: {
    title: "Paradas fuera de ventana",
    action: "Contacte al transportista y al cliente; reprograme la entrega o registre la incidencia.",
  },
  DELAY_RISK: {
    title: "Riesgo de retraso",
    action: "Avise al cliente o reordene la ruta antes de que la ventana se cierre.",
  },
  TRIPS_OVERDUE: {
    title: "Envíos que debieron salir",
    action: "Confirme con el transportista la salida o reprograme el envío.",
  },
  TRIPS_DEPARTED_LATE: {
    title: "Envíos que salieron tarde",
    action: "Revise si las paradas del envío siguen llegando a tiempo.",
  },
  OPEN_EXCEPTIONS: {
    title: "Incidencias abiertas",
    action: "Asigne un responsable a cada incidencia y ciérrela cuando se resuelva.",
  },
  DISPATCH_BLOCKED: {
    title: "Envíos bloqueados para despacho",
    action: "Asigne un vehículo o conductor disponible, o pídalo al transportista.",
  },
  AWAITING_DISPATCH_CONFIRMATION: {
    title: "Despachos del almacén pendientes o que no cuadran",
    action: "Verifique con el almacén el despacho del envío.",
  },
  ORDER_HOLD_ON_COMMITTED_TRIP: {
    title: "Pedidos retenidos en envíos comprometidos",
    action: "Libere la retención o retire el pedido del envío antes de despachar.",
  },
  SETTLEMENT_DISCREPANCIES: {
    title: "Diferencias de facturación abiertas",
    action: "Revise la factura en Liquidaciones y acepte o rechace cada diferencia.",
  },
  FLEET_DOCUMENTS_EXPIRED: {
    title: "Documentos de flota vencidos",
    action: "Renueve el documento o retire el vehículo o conductor de la operación.",
  },
  FLEET_DOCUMENTS_EXPIRING: {
    title: "Documentos de flota por vencer",
    action: "Programe la renovación antes de la fecha de vencimiento.",
  },
  UNPLANNED_ORDERS: {
    title: "Pedidos liberados sin planificar",
    action: "Inclúyalos en una planificación o revise sus retenciones.",
  },
  DRAFT_TRIPS: {
    title: "Envíos en borrador",
    action: "Confirme o descarte los envíos en borrador del día.",
  },
};

export function findingTitle(code: string): string {
  const copy = FINDING_COPY[code];
  return copy ? t(copy.title) : t("Hallazgo de la operación");
}

/** Lo que dijo el modelo o, sin IA, la acción por defecto del hallazgo. */
export function findingAction(finding: Pick<BriefingFindingView, "code" | "whatToDo">): string {
  if (finding.whatToDo) return finding.whatToDo;
  const copy = FINDING_COPY[finding.code];
  return copy ? t(copy.action) : t("Revise el detalle en la pantalla correspondiente.");
}

export const SEVERITY_TONE: Record<FindingSeverity, StatusTone> = {
  CRITICAL: "overdue",
  HIGH: "inProgress",
  MEDIUM: "open",
  LOW: "neutral",
};

const SEVERITY_LABEL: Record<FindingSeverity, string> = {
  CRITICAL: "Crítica",
  HIGH: "Alta",
  MEDIUM: "Media",
  LOW: "Baja",
};

export function severityLabel(severity: FindingSeverity): string {
  return t(SEVERITY_LABEL[severity] ?? severity);
}

/** Una línea por elemento, con la cifra que lo ordena. */
export function itemLabel(code: string, item: FindingItem): string {
  const reference = item.reference ?? "-";
  switch (code) {
    case "STOPS_PAST_WINDOW":
      return item.metric != null ? `${reference} · ${t("{{m}} fuera de ventana", { m: fmtMinutes(item.metric) })}` : reference;
    case "DELAY_RISK":
      // ADR-036: un riesgo predicho trae su probabilidad; el de la regla, solo la referencia.
      return item.metric != null && item.kind?.startsWith("PREDICTED_")
        ? `${reference} · ${t("Riesgo de retraso {{pct}} %", { pct: item.metric })}`
        : reference;
    case "OPEN_EXCEPTIONS":
      return item.kind ? `${reference} · ${enumLabel("tripExceptionType", item.kind)}` : reference;
    case "DISPATCH_BLOCKED":
      return item.kind ? `${reference} · ${enumLabel("blockerReason", item.kind)}` : reference;
    case "AWAITING_DISPATCH_CONFIRMATION":
      return item.kind ? `${reference} · ${enumLabel("advisoryType", item.kind)}` : reference;
    case "SETTLEMENT_DISCREPANCIES":
      return item.amount != null ? `${reference} · ${formatMoney(item.amount, item.currency)}` : reference;
    case "FLEET_DOCUMENTS_EXPIRED":
    case "FLEET_DOCUMENTS_EXPIRING": {
      const type = item.kind ? enumLabel("fleetDocumentType", item.kind) : "";
      const when = item.metric == null ? ""
        : item.metric < 0 ? tp(-item.metric, "vencido hace {{count}} día", "vencido hace {{count}} días")
          : tp(item.metric, "vence en {{count}} día", "vence en {{count}} días");
      return [reference, type, when].filter(Boolean).join(" · ");
    }
    default:
      return reference;
  }
}

/** Una frase para cada motivo por el que no hay texto de la IA. `null` cuando sí lo hay. */
export function aiStatusMessage(status: string): string | null {
  switch (status) {
    case "GENERATED":
      return null;
    case "INSTALLATION_DISABLED":
      return t("La asistencia IA no está activada en esta instalación. Se muestran los hallazgos calculados por reglas.");
    case "NOT_CONFIGURED":
      return t("La asistencia IA está activada pero falta configurar el proveedor. Se muestran los hallazgos calculados por reglas.");
    case "COMPANY_DISABLED":
      return t("La asistencia IA está desactivada para esta empresa (Configuración de la empresa). Se muestran los hallazgos calculados por reglas.");
    case "BUDGET_EXHAUSTED":
      return t("Se agotó el cupo diario de IA de la empresa; se renueva a las 00:00 UTC. Los hallazgos siguen disponibles.");
    case "REFUSED":
      return t("El modelo no quiso redactar este resumen. Los hallazgos siguen disponibles.");
    case "TRUNCATED":
    case "FAILED":
      return t("La IA no respondió a tiempo o con un formato válido. Los hallazgos siguen disponibles; pruebe a regenerar.");
    case "NOTHING_TO_NARRATE":
      return null;
    default:
      return t("La IA no está disponible en este momento.");
  }
}
