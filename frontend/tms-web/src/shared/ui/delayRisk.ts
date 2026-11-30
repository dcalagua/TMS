import type { DelayRiskFactor, RiskBand, RiskProvenance } from "../api/delayRiskApi";
import { t } from "../../lib/i18n";

/**
 * Cómo se dice el riesgo de retraso predictivo (ADR-036). El backend decide la probabilidad, la
 * banda y los motivos con sus cifras; aquí solo se ponen en español. Fuera del componente para
 * probarlo sin montarlo.
 */

export const RISK_BAND_COLOR: Record<RiskBand, "success" | "warning" | "error"> = {
  LOW: "success",
  MEDIUM: "warning",
  HIGH: "error",
};

const BAND_LABEL: Record<RiskBand, string> = {
  LOW: "Riesgo bajo",
  MEDIUM: "Riesgo medio",
  HIGH: "Riesgo alto",
};

export function bandLabel(band: RiskBand): string {
  return t(BAND_LABEL[band] ?? band);
}

/** 0.724 -> "72". */
export function riskPercent(probability: number): string {
  return String(Math.round(probability * 100));
}

const WEEKDAY: Record<string, string> = {
  MONDAY: "lunes",
  TUESDAY: "martes",
  WEDNESDAY: "miércoles",
  THURSDAY: "jueves",
  FRIDAY: "viernes",
  SATURDAY: "sábados",
  SUNDAY: "domingos",
};

/** Un motivo como frase corta: «Transportes X llega tarde a Zona Norte el 40 % de las veces». */
export function factorText(factor: DelayRiskFactor): string {
  const rate = factor.lateRate != null ? riskPercent(factor.lateRate) : null;
  switch (factor.code) {
    case "CARRIER":
      return rate != null
        ? t("{{carrier}} llega tarde el {{rate}} % de las veces", { carrier: factor.label ?? t("el transportista"), rate })
        : factor.label ?? t("el transportista");
    case "CARRIER_ZONE":
      return t("{{carrier}} llega tarde a {{zone}} el {{rate}} % de las veces", {
        carrier: factor.secondaryLabel ?? t("el transportista"),
        zone: factor.label ?? t("esta zona"),
        rate: rate ?? "-",
      });
    case "DESTINATION":
      return t("{{place}}: se llega tarde el {{rate}} % de las veces", { place: factor.label ?? t("este destino"), rate: rate ?? "-" });
    case "ROUTE":
      return t("ruta {{route}}: tarde el {{rate}} % de las veces", { route: factor.label ?? "", rate: rate ?? "-" });
    case "VEHICLE_TYPE":
      return t("tipo de vehículo {{type}}: tarde el {{rate}} % de las veces", { type: factor.label ?? "", rate: rate ?? "-" });
    case "WEEKDAY":
      return t("los {{day}} se llega tarde el {{rate}} % de las veces", {
        day: t(WEEKDAY[factor.value ?? ""] ?? factor.value ?? ""),
        rate: rate ?? "-",
      });
    case "HOUR_BUCKET":
      return t("ventanas que cierran a esta hora: tarde el {{rate}} %", { rate: rate ?? "-" });
    case "PLAN_SLACK":
      if (factor.minutes == null) return t("sin ETA calculada");
      return factor.minutes < 0
        ? t("la ETA ya cae {{m}} min después del cierre de la ventana", { m: -factor.minutes })
        : t("solo {{m}} min de margen antes del cierre de la ventana", { m: factor.minutes });
    case "RUNNING_DELAY":
      return t("viaje {{m}} min atrasado respecto al plan", { m: factor.minutes ?? "-" });
    case "OPEN_INCIDENTS":
      return t("incidencia abierta en el viaje");
    case "LEG_SLOWNESS":
      return factor.ratio != null
        ? t("tramo {{pct}} % más lento que lo planificado", { pct: Math.round((factor.ratio - 1) * 100) })
        : t("tramos más lentos que lo planificado");
    default:
      return factor.code;
  }
}

/** «Riesgo de retraso 72 % · factores: a; b» - la línea del panel lateral. */
export function riskSummary(probability: number, factors: DelayRiskFactor[]): string {
  const head = t("Riesgo de retraso {{pct}} %", { pct: riskPercent(probability) });
  if (factors.length === 0) return head;
  return `${head} · ${t("factores")}: ${factors.map(factorText).join("; ")}`;
}

export function provenanceText(provenance: RiskProvenance | null, sampleSize: number | null): string {
  return provenance === "HISTORY"
    ? t("Aprendido de {{count}} paradas del historial de la empresa.", { count: sampleSize ?? 0 })
    : t("Poco historial: lo estima la regla sobre la ETA del plan.");
}
