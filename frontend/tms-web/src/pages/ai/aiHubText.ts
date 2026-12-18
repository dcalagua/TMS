import type { AiCapability, AiInsight, ValueMetric, ValueReport } from "../../shared/api/aiHubApi";
import type { CellValue } from "../../lib/xlsx";
import { t } from "../../lib/i18n";
import { fmtDecimal, fmtKm, formatMoney, fmtNumber } from "../../lib/locale";

//
// Los textos del Centro de IA y de Valor generado, como funciones puras: el backend manda códigos y
// cifras, y aquí se convierten en frases en el idioma de quien lee. Puras para poder probarlas sin
// montar una pantalla, y para que la fórmula que se exporta a Excel sea la misma que se lee al pasar
// el ratón.
//

/** Qué hace cada capacidad y dónde vive, en el orden del catálogo del backend. */
export const CAPABILITY_TEXT: Record<string, { name: string; what: string; where: string }> = {
  CONTROL_TOWER_COPILOT: {
    name: "Copiloto de la torre de control",
    what: "Ordena los problemas del turno por gravedad y explica por qué importan y qué hacer.",
    where: "Torre de control",
  },
  ASK_TMS: {
    name: "Pregúntale al TMS",
    what: "Responde preguntas en lenguaje natural leyendo sus datos. Solo consulta: no cambia nada.",
    where: "Icono ✨ de la barra superior",
  },
  DELAY_RISK: {
    name: "Riesgo de retraso predictivo",
    what: "Predice qué paradas llegarán tarde, con la probabilidad y los motivos, aprendido de su propia historia.",
    where: "Mapa en vivo y viajes",
  },
  DISCREPANCY_EXPLAINER: {
    name: "Explicar discrepancias de facturas",
    what: "Explica por qué una factura difiere de lo esperado y recomienda aprobar, rechazar o pedir nota de crédito.",
    where: "Auditoría de flete",
  },
  DOCUMENT_READER: {
    name: "Lector de documentos",
    what: "Lee fotos o PDF de facturas, guías y cargos, y valida RUC, totales y números antes de registrar.",
    where: "Auditoría de flete y entrega de documentos",
  },
  ORDER_INTAKE: {
    name: "Crear pedidos desde texto",
    what: "Convierte un correo, un WhatsApp o una hoja desordenada en borradores de pedido para revisar.",
    where: "Pedidos",
  },
  ADDRESS_NORMALIZER: {
    name: "Normalización de direcciones",
    what: "Ordena direcciones escritas a mano para que el geocodificador encuentre el punto correcto.",
    where: "Ubicaciones",
  },
  ROUTE_STOP_ASSISTANT: {
    name: "Asistente de secuencia de rutas",
    what: "Propone el orden de paradas de una ruta maestra; usted lo aplica o lo descarta.",
    where: "Rutas",
  },
  ROUTE_OPTIMIZATION: {
    name: "Optimización de secuencia de viajes",
    what: "Reordena las paradas de un viaje para recorrer menos kilómetros; el ahorro queda registrado.",
    where: "Viajes",
  },
  DRIVER_ASSISTANT: {
    name: "Asistente de voz del conductor",
    what: "El conductor cuenta el problema hablando y la IA propone el tipo de incidencia del formulario.",
    where: "Portal del conductor",
  },
  PROACTIVE_ALERTS: {
    name: "Alertas proactivas",
    what: "Avisa en la campana cuando un viaje en ruta tiene riesgo alto de retraso o el copiloto ve algo crítico.",
    where: "Campana de notificaciones",
  },
};

/** Por qué una capacidad está o no activa, en una frase. */
export function reasonText(capability: AiCapability): string {
  switch (capability.reason) {
    case "ENABLED":
      return t("Activa para esta empresa.");
    case "INSTALLATION_DISABLED":
      return t("La IA no está activada en esta instalación.");
    case "NOT_CONFIGURED":
      return t("Falta configurar el proveedor de IA en el servidor.");
    case "COMPANY_DISABLED":
      return t("Un administrador puede activarla en Configuración de la empresa.");
    case "FEATURE_DISABLED":
      return t("Desactivada por el operador de la instalación para todas las empresas ({{property}}).", {
        property: String(capability.detail.featureSwitchProperty ?? "tms.ai.features"),
      });
    case "ALWAYS_ON":
      return t("Siempre activa: es un algoritmo, no consume tokens.");
    case "HISTORY": {
      const n = Number(capability.detail.sampleSize ?? 0);
      return t("Aprendida de {{n}} paradas de su historia.", { n: fmtNumber(n) });
    }
    case "RULE":
      return t("Aún sin historia suficiente: decide la regla del ETA (no consume tokens).");
    case "PROACTIVE_ON":
      return capability.detail.scheduled
        ? t("Activas: se revisa cada {{n}} min.", { n: Number(capability.detail.intervalMinutes ?? 10) })
        : t("Activas: se revisan al pulsar «Revisar ahora».");
    case "PROACTIVE_OFF":
      return t("Desactivadas para esta empresa.");
    default:
      return capability.reason;
  }
}

// --- avisos del día ---------------------------------------------------------------------------

const PROBLEM_KINDS: Record<string, string> = {
  DELAY_RISK: "Riesgo de retraso",
  INVOICE_DISCREPANCY: "Factura con diferencia",
  FLEET_DOCUMENT_EXPIRED: "Documento vencido",
  FLEET_DOCUMENT_EXPIRING: "Documento por vencer",
  ADDRESS_MISSING_COORDINATES: "Ubicación sin coordenadas",
  ADDRESS_IMPRECISE: "Ubicación imprecisa",
  DRIVER_MESSAGE_UNREAD: "Mensaje del conductor sin leer",
};

export function insightTitle(insight: AiInsight): string {
  return t(PROBLEM_KINDS[insight.kind] ?? insight.kind);
}

/** La frase del aviso: números y códigos, nunca un nombre de persona. */
export function insightText(insight: AiInsight): string {
  const ref = insight.reference ?? "—";
  switch (insight.kind) {
    case "DELAY_RISK":
      return t("Viaje {{ref}}: {{p}} % de probabilidad de llegar tarde a la parada {{stop}}.", {
        ref, p: insight.metric ?? 0, stop: String(insight.args.stop ?? "?"),
      });
    case "INVOICE_DISCREPANCY":
      return t("Factura {{ref}} de {{carrier}}: diferencia de {{amount}} sobre lo esperado.", {
        ref, carrier: String(insight.args.carrier ?? "—"), amount: formatMoney(insight.amount, insight.currency),
      });
    case "FLEET_DOCUMENT_EXPIRED":
      return t("{{ref}}: documento vencido hace {{n}} días.", { ref, n: Math.abs(insight.metric ?? 0) });
    case "FLEET_DOCUMENT_EXPIRING":
      return t("{{ref}}: documento vence en {{n}} días.", { ref, n: insight.metric ?? 0 });
    case "ADDRESS_MISSING_COORDINATES":
      return t("{{ref}} ({{name}}) no tiene coordenadas: no se puede ordenar en una ruta.", {
        ref, name: String(insight.args.name ?? "—"),
      });
    case "ADDRESS_IMPRECISE":
      return t("{{ref}} ({{name}}) solo está ubicada a nivel de distrito o región.", {
        ref, name: String(insight.args.name ?? "—"),
      });
    case "DRIVER_MESSAGE_UNREAD":
      return (insight.metric ?? 0) === 1
        ? t("Viaje {{ref}}: 1 mensaje del conductor sin leer.", { ref })
        : t("Viaje {{ref}}: {{n}} mensajes del conductor sin leer.", { ref, n: insight.metric ?? 0 });
    default:
      return ref;
  }
}

/** La pregunta que «Preguntar a la IA» deja escrita en «Pregúntale al TMS». */
export function insightQuestion(insight: AiInsight): string {
  const ref = insight.reference ?? "";
  switch (insight.kind) {
    case "DELAY_RISK":
      return t("¿Por qué el viaje {{ref}} tiene riesgo de retraso y qué puedo hacer ahora?", { ref });
    case "INVOICE_DISCREPANCY":
      return t("¿Qué facturas tienen diferencias abiertas y cuál es la de {{ref}}?", { ref });
    case "FLEET_DOCUMENT_EXPIRED":
    case "FLEET_DOCUMENT_EXPIRING":
      return t("¿Qué documentos de flota vencen esta semana y cuáles bloquean viajes?");
    case "ADDRESS_MISSING_COORDINATES":
    case "ADDRESS_IMPRECISE":
      return t("¿Qué viajes de hoy van a ubicaciones sin coordenadas precisas?");
    case "DRIVER_MESSAGE_UNREAD":
      return t("¿Cómo va el viaje {{ref}} y tiene incidencias abiertas?", { ref });
    default:
      return t("¿Qué debería revisar primero hoy?");
  }
}

// --- valor generado ---------------------------------------------------------------------------

export const METRIC_LABEL: Record<string, string> = {
  OPTIMIZATION_SAVINGS: "Ahorro por rutas optimizadas",
  INVOICE_RECOVERED: "Dinero recuperado en facturas",
  KM_SAVED: "Kilómetros ahorrados",
  CO2_AVOIDED: "CO₂ evitado",
  PLANNING_HOURS_SAVED: "Horas de planificación ahorradas",
  DOCUMENTS_READ: "Documentos leídos por IA",
  ORDER_INTAKES: "Pedidos leídos desde texto",
  CUSTOMER_SATISFACTION: "Satisfacción de clientes",
};

export const UNAVAILABLE_TEXT: Record<string, string> = {
  NO_PERMISSION: "Sin permiso para ver la fuente de esta cifra.",
  NO_COST_PER_KM: "Configure el costo por km (o perfiles de costo de flota propia) para valorizar los km.",
  NO_EMISSION_FACTOR: "Ningún tipo de vehículo tiene factor de emisión: configúrelo o defina un factor por defecto.",
  NO_SURVEYS: "Ningún cliente calificó una entrega en el periodo.",
};

function num(value: unknown): number | null {
  return typeof value === "number" && Number.isFinite(value) ? value : null;
}

/** Valor principal de la baldosa, formateado según su unidad. */
export function metricValueText(metric: ValueMetric, currency: string): string {
  if (!metric.available) return "—";
  switch (metric.unit) {
    case "MONEY":
      return formatMoney(metric.money ?? metric.value, metric.currency ?? currency);
    case "KM":
      return fmtKm(metric.value);
    case "KG_CO2E":
      return `${fmtDecimal(metric.value, 1)} kg CO₂e`;
    case "HOURS":
      return `${fmtDecimal(metric.value, 1)} h`;
    case "RATING":
      return `${fmtDecimal(metric.value, 1)} / 5`;
    default:
      return fmtNumber(metric.value);
  }
}

export interface FormulaText {
  formula: string;
  source: string;
  /** Las suposiciones de la empresa que entran en la cifra (vacío si es pura medición). */
  assumptions: string[];
}

/**
 * «¿Cómo se calcula?»: la fórmula con los números que usó el servidor, y de dónde salen. Lo que
 * es suposición de la empresa se nombra aparte, para que nadie lo confunda con una medición.
 */
export function formulaOf(metric: ValueMetric, report: ValueReport): FormulaText {
  const i = metric.inputs;
  const currency = report.currency;
  const labor = num(i.hourlyLaborCost);
  switch (metric.code) {
    case "KM_SAVED":
      return {
        formula: t("Σ (km antes − km después) de {{n}} viajes cuya secuencia aplicó el optimizador: {{before}} − {{after}}.", {
          n: Number(i.trips ?? 0), before: fmtKm(num(i.baselineKm)), after: fmtKm(num(i.resultKm)),
        }),
        source: t("Viajes: kilómetros antes y después de optimizar (registro de cada viaje). Viajes cancelados o reordenados a mano no cuentan."),
        assumptions: [],
      };
    case "OPTIMIZATION_SAVINGS": {
      const source = String(i.costPerKmSource ?? "NONE");
      return {
        formula: t("{{km}} ahorrados × {{cost}} por km.", {
          km: fmtKm(num(i.kmSaved)), cost: formatMoney(num(i.costPerKm), currency),
        }),
        source: source === "SETTING"
          ? t("Costo por km definido por la empresa.")
          : source === "OWN_FLEET_PROFILES"
            ? t("Costo por km: promedio de combustible + mantenimiento + depreciación por km de {{n}} perfiles de costo de flota propia.", { n: Number(i.profiles ?? 0) })
            : t("Sin costo por km configurado."),
        assumptions: source === "SETTING" ? [t("Costo por km: {{cost}}", { cost: formatMoney(num(i.costPerKm), currency) })] : [],
      };
    }
    case "CO2_AVOIDED": {
      const fallback = num(i.fallbackFactor);
      return {
        formula: t("Σ km ahorrados × factor de emisión del tipo de vehículo. {{with}} con factor propio, {{fallback}} con factor por defecto, {{without}} sin factor (no cuentan).", {
          with: fmtKm(num(i.kmWithFactor)), fallback: fmtKm(num(i.kmWithFallback)), without: fmtKm(num(i.kmWithoutFactor)),
        }),
        source: t("Factor de emisión (kg CO₂e/km) de cada tipo de vehículo."),
        assumptions: fallback !== null && (num(i.kmWithFallback) ?? 0) > 0
          ? [t("Factor por defecto: {{f}} kg CO₂e/km", { f: fmtDecimal(fallback, 2) })] : [],
      };
    }
    case "PLANNING_HOURS_SAVED":
      return {
        formula: labor !== null
          ? t("{{n}} viajes optimizados × {{m}} min ÷ 60 × {{cost}} por hora.", { n: Number(i.trips ?? 0), m: Number(i.minutesPerTrip ?? 0), cost: formatMoney(labor, currency) })
          : t("{{n}} viajes optimizados × {{m}} min ÷ 60.", { n: Number(i.trips ?? 0), m: Number(i.minutesPerTrip ?? 0) }),
        source: t("Viajes optimizados del periodo."),
        assumptions: [
          t("Minutos de planificación ahorrados por viaje: {{m}}", { m: Number(i.minutesPerTrip ?? 0) }),
          ...(labor !== null ? [t("Costo de una hora de oficina: {{cost}}", { cost: formatMoney(labor, currency) })] : []),
        ],
      };
    case "INVOICE_RECOVERED": {
      const others = (i.otherCurrencies ?? {}) as Record<string, number>;
      const otherText = Object.entries(others).map(([code, amount]) => formatMoney(amount, code)).join(", ");
      return {
        formula: t("Σ diferencias por encima de lo esperado (fuera de tolerancia) que se rechazaron, por fecha de factura. Observado: {{observed}}; {{n}} facturas con diferencia.", {
          observed: formatMoney(num(i.observed), currency), n: Number(i.invoicesWithDiscrepancy ?? 0),
        }) + (otherText ? " " + t("En otras monedas (no se suman): {{list}}.", { list: otherText }) : ""),
        source: t("Auditoría de flete: diferencias rechazadas o facturas rechazadas."),
        assumptions: [],
      };
    }
    case "DOCUMENTS_READ":
    case "ORDER_INTAKES":
      return {
        formula: labor !== null
          ? t("{{n}} lecturas correctas × {{m}} min ÷ 60 = {{h}} h × {{cost}} por hora.", { n: Number(i.count ?? 0), m: Number(i.minutesEach ?? 0), h: fmtDecimal(num(i.hours), 1), cost: formatMoney(labor, currency) })
          : t("{{n}} lecturas correctas × {{m}} min ÷ 60 = {{h}} h.", { n: Number(i.count ?? 0), m: Number(i.minutesEach ?? 0), h: fmtDecimal(num(i.hours), 1) }),
        source: t("Registro de uso de IA: llamadas con resultado correcto."),
        assumptions: [
          t("Minutos de digitación ahorrados por lectura: {{m}}", { m: Number(i.minutesEach ?? 0) }),
          ...(labor !== null ? [t("Costo de una hora de oficina: {{cost}}", { cost: formatMoney(labor, currency) })] : []),
        ],
      };
    case "CUSTOMER_SATISFACTION":
      return {
        formula: t("Promedio de {{n}} calificaciones (1 a 5). Primer tramo {{first}}, último tramo {{last}}; índice tipo NPS {{score}}.", {
          n: Number(i.surveys ?? 0), first: fmtDecimal(num(i.firstAverage), 1), last: fmtDecimal(num(i.lastAverage), 1),
          score: i.score === null || i.score === undefined ? "—" : String(i.score),
        }),
        source: t("Encuestas de entrega del enlace de seguimiento."),
        assumptions: [],
      };
    default:
      return { formula: "", source: "", assumptions: [] };
  }
}

/** Las filas del Excel: una por cifra, con su fórmula y su fuente, y luego la tendencia. */
export function valueReportRows(report: ValueReport): CellValue[][] {
  const rows: CellValue[][] = [
    [t("Valor generado"), `${report.from} → ${report.to}`],
    [t("Total en {{currency}}", { currency: report.currency }), report.totalMoney],
    [t("Horas ahorradas (estimación)"), report.totalHours],
    [],
    [t("Cifra"), t("Valor"), t("Unidad"), t("Dinero"), t("Moneda"), t("Suposición"), t("Fórmula"), t("Fuente")],
  ];
  for (const metric of report.metrics) {
    const formula = formulaOf(metric, report);
    rows.push([
      t(METRIC_LABEL[metric.code] ?? metric.code),
      metric.available ? metric.value : null,
      metric.unit,
      metric.money,
      metric.currency,
      metric.assumption ? t("Sí") : t("No"),
      metric.available ? formula.formula : t(UNAVAILABLE_TEXT[metric.unavailableReason ?? ""] ?? "—"),
      formula.source,
    ]);
  }
  rows.push([], [t("Desde"), t("Hasta"), t("Km ahorrados"), t("Ahorro rutas"), t("Recuperado"), t("Horas"),
    t("Valor de horas"), t("CO₂ (kg)"), t("Satisfacción")]);
  for (const point of report.trend) {
    rows.push([point.start, point.end, point.kmSaved, point.optimizationMoney, point.recoveredMoney, point.hoursSaved,
      point.laborMoney, point.co2Kg, point.satisfactionAverage]);
  }
  return rows;
}
