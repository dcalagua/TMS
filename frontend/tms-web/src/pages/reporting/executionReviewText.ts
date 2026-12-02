import type {
  ExecutionFinding, ExecutionFindingType, ExecutionFindingSeverity, GpsQuality,
} from "../../shared/api/executionReviewApi";
import type { StatusTone } from "../../theme";
import { t } from "../../lib/i18n";
import { fmtDateTime, fmtDecimal, fmtMinutes, fmtTime } from "../../lib/locale";
import { fmtDistance } from "../trips/arrivalDistance";

/**
 * Las palabras de la retroalimentación de viajes, en un solo lugar: la tarjeta del viaje, el reporte y
 * sus pruebas dicen lo mismo con las mismas palabras.
 */

export const FINDING_LABEL: Record<ExecutionFindingType, string> = {
  LONG_STOP: "Detención prolongada",
  SLOW_MOVEMENT: "Tránsito lento (congestión probable)",
  CUSTOMER_WAIT: "Espera en el cliente",
  DEPOT_DELAY: "Salida tardía del almacén",
  OUT_OF_SEQUENCE: "Parada fuera de orden",
  ARRIVAL_NOT_MARKED: "Llegada no marcada",
  LOCATION_MISMATCH: "Ubicación del cliente a verificar",
};

/** Un tipo que el servidor agregue después se muestra con su código, nunca rompe la pantalla. */
export function findingLabel(type: string): string {
  return t(FINDING_LABEL[type as ExecutionFindingType] ?? type);
}

export const GPS_QUALITY_LABEL: Record<GpsQuality, string> = {
  COMPLETE: "GPS completo",
  PARTIAL: "GPS parcial: hallazgos incompletos",
  NONE: "Sin GPS: solo hallazgos por horarios",
};

export const GPS_QUALITY_TONE: Record<GpsQuality, StatusTone> = {
  COMPLETE: "done",
  PARTIAL: "inProgress",
  NONE: "neutral",
};

export function severityTone(severity: ExecutionFindingSeverity): StatusTone {
  return severity === "WARNING" ? "overdue" : "inProgress";
}

export function severityLabel(severity: ExecutionFindingSeverity): string {
  return severity === "WARNING" ? t("Atención") : t("Informativo");
}

function numberOf(value: unknown): number | null {
  return typeof value === "number" && Number.isFinite(value) ? value : null;
}

function textOf(value: unknown): string | null {
  return typeof value === "string" && value.trim() !== "" ? value : null;
}

/**
 * La frase que explica un hallazgo: con qué se compara y cuánto se desvió. Solo usa lo que el servidor
 * mandó; un dato ausente se omite, nunca se inventa.
 */
export function findingSentence(finding: ExecutionFinding): string {
  const parts: string[] = [];
  const detail = finding.detail ?? {};
  switch (finding.type) {
    case "LONG_STOP":
      if (finding.durationMinutes != null) parts.push(t("Detenido {{d}} fuera de una parada", { d: fmtMinutes(finding.durationMinutes) }));
      if (detail.ongoing === true) parts.push(t("sigue detenido"));
      break;
    case "SLOW_MOVEMENT": {
      const speed = numberOf(detail.averageSpeedKph);
      if (finding.durationMinutes != null) parts.push(t("{{d}} avanzando lento", { d: fmtMinutes(finding.durationMinutes) }));
      if (speed != null) parts.push(t("velocidad media {{v}} km/h", { v: fmtDecimal(speed, 1) }));
      break;
    }
    case "CUSTOMER_WAIT":
    case "DEPOT_DELAY": {
      if (finding.actualMinutes != null && finding.expectedMinutes != null) {
        parts.push(t("{{actual}} contra {{expected}} previstos", {
          actual: fmtMinutes(finding.actualMinutes), expected: fmtMinutes(finding.expectedMinutes),
        }));
      } else if (finding.durationMinutes != null) {
        parts.push(t("{{d}} de demora", { d: fmtMinutes(finding.durationMinutes) }));
      }
      const planned = textOf(detail.plannedDepartureAt);
      const actual = textOf(detail.actualDepartureAt);
      if (planned && actual) parts.push(t("salida prevista {{p}}, real {{a}}", { p: fmtTime(planned), a: fmtTime(actual) }));
      const inside = numberOf(detail.minutesInsideGeofence);
      if (inside != null) parts.push(t("{{d}} dentro del almacén", { d: fmtMinutes(inside) }));
      break;
    }
    case "OUT_OF_SEQUENCE": {
      const planned = numberOf(detail.plannedSequence);
      const actual = numberOf(detail.actualOrder);
      if (planned != null && actual != null) parts.push(t("prevista como {{p}}.ª, atendida {{a}}.ª", { p: planned, a: actual }));
      break;
    }
    case "ARRIVAL_NOT_MARKED": {
      const inside = numberOf(detail.minutesInsideGeofence);
      parts.push(t("el GPS estuvo en el cliente sin que se marcara «Llegué»"));
      if (inside != null) parts.push(t("{{d}} dentro del radio", { d: fmtMinutes(inside) }));
      break;
    }
    case "LOCATION_MISMATCH":
      if (finding.distanceM != null) parts.push(t("llegada a {{d}} de la ubicación registrada", { d: fmtDistance(finding.distanceM / 1000) }));
      break;
    default:
      break;
  }
  return parts.join(" · ");
}

/** «08:15 → 08:52», o solo el inicio si no hay fin. */
export function findingWhen(finding: ExecutionFinding): string {
  return finding.endedAt
    ? `${fmtDateTime(finding.startedAt)} → ${fmtTime(finding.endedAt)}`
    : fmtDateTime(finding.startedAt);
}
