import type { DrivinComparisonView, DrivinField, DrivinSideView } from "../../shared/api/drivinComparisonApi";
import type { CellValue } from "../../lib/xlsx";
import { t } from "../../lib/i18n";
import { fmtNumber } from "../../lib/locale";

/**
 * La lógica del «Comparador Drivin vs EBIM» sin React: la frase de titular, los nombres de los
 * campos del mapeo, los colores por vehículo y las filas del Excel. Todo sale de las cifras que
 * midió el backend con una sola regla; aquí no se recalcula nada.
 */

/** «EBIM recorre 33 % menos km con 2 camiones menos», o la variante que corresponda. */
export function headline(view: DrivinComparisonView): string {
  const { kmPercent, vehicles } = view.savings;
  const percent = fmtNumber(Math.abs(kmPercent), { maximumFractionDigits: 0 });
  if (kmPercent > 0 && vehicles > 1) return t("EBIM recorre {{p}} % menos km con {{n}} camiones menos", { p: percent, n: vehicles });
  if (kmPercent > 0 && vehicles === 1) return t("EBIM recorre {{p}} % menos km con 1 camión menos", { p: percent });
  if (kmPercent > 0) return t("EBIM recorre {{p}} % menos km con la misma flota", { p: percent });
  if (vehicles > 0) return t("EBIM atiende las mismas paradas con {{n}} camiones menos", { n: vehicles });
  return t("EBIM y Drivin quedan parejos en kilómetros: revise el detalle por ruta");
}

/** Lo que dice el subtítulo debajo del titular. */
export function subline(view: DrivinComparisonView): string {
  return t("{{stops}} paradas · {{routes}} rutas de Drivin · mismo depósito, misma flota y misma regla de medición",
    { stops: view.drivin.stops, routes: view.drivin.routes.length });
}

const FIELD_LABELS: Record<DrivinField, string> = {
  ROUTE: "Ruta", VEHICLE: "Vehículo / patente", SEQUENCE: "Secuencia", CUSTOMER_CODE: "Código cliente",
  CUSTOMER_NAME: "Cliente", ADDRESS: "Dirección", DISTRICT: "Distrito / comuna", LATITUDE: "Latitud",
  LONGITUDE: "Longitud", COORDINATES: "Coordenadas (lat, lon)", WINDOW_START: "Ventana inicio",
  WINDOW_END: "Ventana fin", WINDOW: "Ventana (rango)", SERVICE_MINUTES: "Tiempo de servicio (min)",
  WEIGHT_KG: "Peso (kg)", VOLUME_M3: "Volumen (m³)", ROUTE_KM: "Km de Drivin", CAPACITY_KG: "Capacidad (kg)",
  CAPACITY_M3: "Capacidad (m³)", DEPOT_LATITUDE: "Latitud del depósito", DEPOT_LONGITUDE: "Longitud del depósito",
};

export function fieldLabel(field: DrivinField): string {
  return t(FIELD_LABELS[field]);
}

/** Doce tonos distinguibles; se repiten a partir de la ruta 13 (lo dice la tabla, no solo el color). */
const ROUTE_COLORS = [
  "#1E88E5", "#E53935", "#43A047", "#FB8C00", "#8E24AA", "#00ACC1", "#F4511E", "#3949AB", "#C0CA33", "#D81B60",
  "#6D4C41", "#00897B",
];

export function routeColor(index: number): string {
  return ROUTE_COLORS[index % ROUTE_COLORS.length];
}

/** «Misma regla de medición para ambos planes: distancias por carretera | estimadas en línea recta». */
export function rulerNote(view: DrivinComparisonView): string {
  return view.distanceMode === "ROAD"
    ? t("Misma regla de medición para ambos planes: distancias por carretera.")
    : t("Misma regla de medición para ambos planes: distancias estimadas en línea recta.");
}

/** El libro de Excel: una fila por ruta de cada plan y el total de cada uno. */
export function excelRows(view: DrivinComparisonView): CellValue[][] {
  const rows: CellValue[][] = [[
    t("Plan"), t("Ruta"), t("Vehículo"), t("Paradas"), t("Km"), t("Horas"), t("Paradas tarde"), t("Carga (kg)"),
    t("Uso de capacidad (%)"), t("Km informados por Drivin"), t("Costo estimado"),
  ]];
  const side = (label: string, plan: DrivinSideView) => {
    plan.routes.forEach((route) => rows.push([
      label, route.routeId, route.vehicle, route.stops, route.km, round1(route.minutes / 60), route.lateStops,
      route.loadKg, route.utilisationPercent, route.reportedKm, route.cost,
    ]));
    rows.push([label, t("TOTAL"), t("{{n}} vehículos", { n: plan.vehiclesUsed }), plan.stops, plan.km, plan.hours,
      plan.lateStops, null, plan.utilisationPercent, plan.reportedKm, plan.cost]);
  };
  side("Drivin", view.drivin);
  side("EBIM", view.ebim);
  rows.push([]);
  rows.push([t("Ahorro EBIM (km)"), null, null, null, view.savings.km, view.savings.hours, view.savings.lateStops,
    null, null, null, view.savings.cost]);
  rows.push([t("Ahorro EBIM (%)"), null, null, null, view.savings.kmPercent, view.savings.hoursPercent, null, null,
    null, null, view.savings.costPercent]);
  rows.push([rulerNote(view)]);
  return rows;
}

function round1(value: number): number {
  return Math.round(value * 10) / 10;
}
