import type {
  FleetScenarioRequest, FleetScenarioResult, FleetSimulationView,
} from "../../shared/api/fleetSimulationApi";
import { t } from "../../lib/i18n";
import { formatMoney } from "../../lib/locale";

/** El tope del servidor (`tms.planning.fleet-simulation.max-scenarios`), la flota actual incluida. */
export const MAX_SCENARIOS = 8;

/** Lo que el planificador elige en el formulario del simulador. */
export interface SimulatorForm {
  /** Barrido de flota: de cuántos camiones a cuántos. */
  sweep: boolean;
  sweepFrom: number;
  sweepTo: number;
  /** Tipo de camión del barrido; vacío = el tipo más común de la flota libre. */
  vehicleTypeId: string;
  widen: boolean;
  widenMinutes: number;
  secondDepot: boolean;
  depotId: string;
  vehiclesAtDepot: number;
}

export function defaultForm(availableVehicles: number): SimulatorForm {
  const base = Math.max(1, availableVehicles);
  return {
    sweep: true,
    sweepFrom: Math.max(1, base - 2),
    sweepTo: base + 1,
    vehicleTypeId: "",
    widen: false,
    widenMinutes: 30,
    secondDepot: false,
    depotId: "",
    vehiclesAtDepot: Math.max(1, Math.floor(base / 2)),
  };
}

/**
 * Los escenarios que se piden al servidor. La flota actual no se pide: el servidor la simula
 * siempre, primero, como línea base. El barrido se recorta para no pasar del tope.
 */
export function buildScenarios(form: SimulatorForm): FleetScenarioRequest[] {
  const scenarios: FleetScenarioRequest[] = [];
  const room = MAX_SCENARIOS - 1 - (form.widen ? 1 : 0) - (form.secondDepot && form.depotId ? 1 : 0);
  if (form.sweep) {
    const from = Math.max(1, Math.min(form.sweepFrom, form.sweepTo));
    const to = Math.max(form.sweepFrom, form.sweepTo);
    for (let size = from; size <= to && scenarios.length < room; size++) {
      scenarios.push({ kind: "FLEET_SIZE", vehicles: size, vehicleTypeId: form.vehicleTypeId || undefined });
    }
  }
  if (form.widen) {
    scenarios.push({ kind: "WIDER_WINDOWS", windowMinutes: form.widenMinutes });
  }
  if (form.secondDepot && form.depotId) {
    scenarios.push({ kind: "SECOND_DEPOT", depotId: form.depotId, vehiclesAtDepot: form.vehiclesAtDepot });
  }
  return scenarios;
}

/** Cuántos escenarios correrán, la flota actual incluida - lo que se muestra antes de simular. */
export function scenarioCount(form: SimulatorForm): number {
  return 1 + buildScenarios(form).length;
}

/** El nombre corto de un escenario en la tabla y en el gráfico. */
export function scenarioLabel(result: FleetScenarioResult): string {
  switch (result.kind) {
    case "CURRENT_FLEET":
      return t("Flota actual ({{n}})", { n: result.fleetSize });
    case "FLEET_SIZE":
      return result.vehicleTypeCode
        ? t("{{n}} camiones {{type}}", { n: result.requestedVehicles ?? result.fleetSize, type: result.vehicleTypeCode })
        : t("{{n}} camiones", { n: result.requestedVehicles ?? result.fleetSize });
    case "VEHICLE_MIX":
      return result.mix.map((entry) => `${entry.count} × ${entry.vehicleTypeCode ?? "?"}`).join(" + ");
    case "WIDER_WINDOWS":
      return t("Ventanas +{{m}} min", { m: result.windowMinutes ?? 0 });
    case "SECOND_DEPOT":
      return t("2.º depósito {{depot}}", { depot: result.depotCode ?? "" });
  }
}

/** Lo que pasa con lo que queda fuera de hora o sin asignar, en palabras. */
function shortfall(result: FleetScenarioResult): string {
  const parts: string[] = [];
  if (result.lateOrders > 0) parts.push(t("{{n}} paradas tarde", { n: result.lateOrders }));
  if (result.unplannedOrders > 0) parts.push(t("{{n}} sin asignar", { n: result.unplannedOrders }));
  return parts.join(t(" y "));
}

/**
 * La frase que resume la simulación, como la diría un jefe de operaciones:
 * «Con 9 camiones atiendes todo a tiempo; con 8, 4 paradas tarde; ahorro S/ 1.240/día vs hoy».
 *
 * Solo dice lo que los números dicen: sin costo conocido no hay ahorro, y si ningún escenario
 * atiende todo a tiempo lo dice así en lugar de recomendar algo que no cumple.
 */
export function headline(view: FleetSimulationView): string | null {
  const best = view.scenarios.find((result) => result.id === view.recommendedId);
  if (!best) return null;
  const pieces: string[] = [];

  if (view.recommendation === "ALL_ON_TIME_FEWEST_VEHICLES") {
    pieces.push(best.kind === "CURRENT_FLEET"
      ? t("Con tu flota actual atiendes todo a tiempo usando {{n}} camiones", { n: best.vehiclesUsed })
      : t("Con {{n}} camiones atiendes todo a tiempo", { n: best.vehiclesUsed }));
    // El escenario de flota inmediatamente más chico que el recomendado, si alguno se quedó corto.
    const smaller = view.scenarios
      .filter((r) => r.status === "SOLVED" && (r.kind === "FLEET_SIZE" || r.kind === "CURRENT_FLEET")
        && r.fleetSize < best.fleetSize && (r.lateOrders > 0 || r.unplannedOrders > 0))
      .sort((a, b) => b.fleetSize - a.fleetSize)[0];
    if (smaller) {
      pieces.push(t("con {{n}}, {{what}}", { n: smaller.fleetSize, what: shortfall(smaller) }));
    }
  } else {
    pieces.push(t("Ningún escenario atiende todo a tiempo; el mejor es «{{label}}» con {{what}}",
      { label: scenarioLabel(best), what: shortfall(best) }));
  }

  if (best.kind !== "CURRENT_FLEET" && best.costDeltaVsBaseline !== null && best.currency) {
    if (best.costDeltaVsBaseline < 0) {
      pieces.push(t("ahorro {{amount}}/día vs hoy", { amount: formatMoney(-best.costDeltaVsBaseline, best.currency) }));
    } else if (best.costDeltaVsBaseline > 0) {
      pieces.push(t("{{amount}}/día más que hoy", { amount: formatMoney(best.costDeltaVsBaseline, best.currency) }));
    }
  }
  return pieces.join("; ");
}

/** Por qué un escenario no tiene costo, en una frase que dice qué hacer. */
export function costUnavailableLabel(reason: FleetScenarioResult["costUnavailable"]): string {
  switch (reason) {
    case "NO_AGREEMENT_FOR_SOME_TRIP": return t("Falta tarifa para algún viaje");
    case "OWN_FLEET_NOT_COSTABLE": return t("Falta perfil de costo de flota propia");
    case "MIXED_CURRENCIES": return t("Monedas distintas");
    case "NO_TRIPS": return t("Sin viajes");
    case "NOT_SOLVED": return t("No resuelto");
    default: return "—";
  }
}

/** Por qué un escenario no pudo construirse. */
export function invalidReasonLabel(reason: string | null): string {
  switch (reason) {
    case "UNKNOWN_VEHICLE_TYPE": return t("Tipo de vehículo sin camiones");
    case "NO_FLEET": case "NO_FREE_FLEET": return t("No hay flota libre ese día");
    case "DEPOT_NOT_FOUND": return t("Depósito no encontrado");
    case "DEPOT_WITHOUT_COORDINATES": return t("El depósito no tiene coordenadas");
    case "DEPOT_IS_THE_RUN_ORIGIN": return t("Es el mismo origen del plan");
    case "FLEET_TOO_SMALL_TO_SPLIT": return t("La flota es muy chica para repartirla");
    case "FLEET_TOO_LARGE": return t("Flota demasiado grande");
    case "SOLVER_FAILED": return t("El optimizador falló");
    default: return reason ?? "—";
  }
}
