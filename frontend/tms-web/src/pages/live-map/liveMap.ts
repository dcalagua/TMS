import type { LiveMarkerState, LiveTripDetail, LiveVehicle } from "../../shared/api/liveFleetApi";
import type { LiveMapRoute, LiveMapVehicle } from "../../shared/maps/LiveFleetMap";
import type { DelayRiskTrip } from "../../shared/api/delayRiskApi";
import { riskPercent } from "../../shared/ui/delayRisk";
import { t } from "../../lib/i18n";
import { fmtMinutes } from "../../lib/locale";

/**
 * Lo que la pantalla «Mapa en vivo» (ADR-033) decide sin React: colores y nombres de cada estado,
 * el orden de la lista, los filtros y cómo se dice "hace cuánto". Se prueba aparte.
 */

/** Rojo, ámbar, gris y verde de la paleta de estados del producto: color y palabra, nunca solo color. */
export const LIVE_STATE_COLOR: Record<LiveMarkerState, string> = {
  ON_TIME: "#2E7D32",
  AT_RISK: "#ED6C02",
  LATE: "#D32F2F",
  NO_SIGNAL: "#757575",
  UNKNOWN: "#1976D2",
};

export const LIVE_STATE_LABEL: Record<LiveMarkerState, string> = {
  ON_TIME: "A tiempo",
  AT_RISK: "En riesgo",
  LATE: "Atrasado",
  NO_SIGNAL: "Sin señal",
  UNKNOWN: "Sin ETA",
};

/** Lo urgente arriba: atrasado, en riesgo, sin señal, sin ETA, a tiempo. */
export const LIVE_STATE_ORDER: LiveMarkerState[] = ["LATE", "AT_RISK", "NO_SIGNAL", "UNKNOWN", "ON_TIME"];

export interface LiveFilters {
  q: string;
  carrierId: string;
  state: LiveMarkerState | "";
}

export const EMPTY_LIVE_FILTERS: LiveFilters = { q: "", carrierId: "", state: "" };

const normalize = (value: string) => value.normalize("NFD").replace(/[̀-ͯ]/g, "").toLowerCase().trim();

export function filterVehicles(vehicles: LiveVehicle[], filters: LiveFilters): LiveVehicle[] {
  const q = normalize(filters.q);
  return vehicles.filter((vehicle) => {
    if (filters.state && vehicle.state !== filters.state) return false;
    if (filters.carrierId && vehicle.carrierId !== filters.carrierId) return false;
    if (!q) return true;
    return [vehicle.vehiclePlate, vehicle.shipmentNumber, vehicle.driverName, vehicle.carrierName, vehicle.nextStop?.name]
      .some((field) => field != null && normalize(field).includes(q));
  });
}

export function sortVehicles(vehicles: LiveVehicle[]): LiveVehicle[] {
  const rank = (state: LiveMarkerState) => LIVE_STATE_ORDER.indexOf(state);
  return [...vehicles].sort((a, b) =>
    rank(a.state) - rank(b.state)
    || (b.nextStop?.minutesLate ?? 0) - (a.nextStop?.minutesLate ?? 0)
    || a.shipmentNumber.localeCompare(b.shipmentNumber));
}

/** Los transportistas presentes en la flota en ruta, para el filtro: sin pedir el maestro. */
export function carriersOf(vehicles: LiveVehicle[]): { id: string; name: string }[] {
  const byId = new Map<string, string>();
  for (const vehicle of vehicles) {
    if (vehicle.carrierId) byId.set(vehicle.carrierId, vehicle.carrierName ?? vehicle.carrierId);
  }
  return [...byId.entries()].map(([id, name]) => ({ id, name })).sort((a, b) => a.name.localeCompare(b.name));
}

export function countByState(vehicles: LiveVehicle[]): Record<LiveMarkerState, number> {
  const counts: Record<LiveMarkerState, number> = { ON_TIME: 0, AT_RISK: 0, LATE: 0, NO_SIGNAL: 0, UNKNOWN: 0 };
  vehicles.forEach((vehicle) => { counts[vehicle.state] += 1; });
  return counts;
}

/** "12 s", "3 min", "2 h 5 min": lo que cabe en «Actualizado hace …». */
export function formatAge(seconds: number): string {
  const s = Math.max(0, Math.floor(seconds));
  if (s < 60) return `${s} s`;
  const minutes = Math.floor(s / 60);
  if (minutes < 60) return `${minutes} min`;
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  return rest === 0 ? `${hours} h` : `${hours} h ${rest} min`;
}

/** Segundos desde una marca ISO; 0 para una marca inválida o futura. */
export function secondsSince(iso: string | number | null | undefined, now: number): number {
  if (iso == null) return 0;
  const at = typeof iso === "number" ? iso : Date.parse(iso);
  return Number.isFinite(at) ? Math.max(0, (now - at) / 1000) : 0;
}

/**
 * Los proveedores GPS por su nombre comercial (V85). La fuente es el slug que guardó la conexión:
 * `geotab` y `wialon` para los adaptadores, y el que eligió la empresa para un webhook genérico.
 */
const GPS_VENDOR_NAMES: Record<string, string> = {
  geotab: "Geotab",
  wialon: "Wialon",
  sitrack: "Sitrack",
  wisetrack: "Wisetrack",
  tracktec: "Tracktec",
  drivetech: "Drivetech",
  "gps-webhook": "webhook",
};

/** Quién dijo dónde está: el celular del portal, la app del conductor, la simulación de demo o un GPS. */
/** La posición la mandó el teléfono del conductor (portal web o app), no un GPS del camión. */
export function isDeviceSource(source: string | null | undefined): boolean {
  return source === "carrier-portal" || source === "carrier-app";
}

export function sourceLabel(source: string | null | undefined): { text: string; provider?: string } {
  if (source === "carrier-portal") return { text: "Celular del conductor" };
  if (source === "carrier-app") return { text: "App del conductor" };
  if (source === "demo-simulator") return { text: "Simulación (demo)" };
  const slug = source ?? "";
  return { text: "GPS {{provider}}", provider: GPS_VENDOR_NAMES[slug] ?? slug };
}

/** "HH:mm" de una ventana "HH:mm:ss". */
export function windowTime(value: string | null | undefined): string {
  return value ? value.slice(0, 5) : "";
}

/** Los vehículos que sí se pueden poner en el mapa. */
export function mappable(vehicles: LiveVehicle[]): (LiveVehicle & { position: NonNullable<LiveVehicle["position"]> })[] {
  return vehicles.filter((vehicle): vehicle is LiveVehicle & { position: NonNullable<LiveVehicle["position"]> } =>
    vehicle.position !== null);
}

/** El mapa necesita forma de marcador; la API da forma de viaje. */
export function toMapVehicles(vehicles: LiveVehicle[], risks?: Map<string, DelayRiskTrip>): LiveMapVehicle[] {
  return mappable(vehicles).map((vehicle) => {
    const name = vehicle.vehiclePlate ?? vehicle.shipmentNumber;
    const risk = risks?.get(vehicle.tripId);
    // ADR-036: la etiqueta del camión lleva su riesgo cuando es medio o alto; el bajo no grita.
    const showsRisk = risk?.probability != null && (risk.band === "MEDIUM" || risk.band === "HIGH");
    const riskTag = showsRisk ? ` · ${riskPercent(risk.probability!)} %` : "";
    return {
      id: vehicle.tripId,
      latitude: vehicle.position.latitude,
      longitude: vehicle.position.longitude,
      color: LIVE_STATE_COLOR[vehicle.state],
      heading: vehicle.position.headingDegrees,
      label: `${name}${riskTag}`,
      title: `${name} · ${t(LIVE_STATE_LABEL[vehicle.state])}`
        + (risk?.probability != null ? ` · ${t("Riesgo de retraso {{pct}} %", { pct: riskPercent(risk.probability) })}` : ""),
    };
  });
}

/** La ruta del vehículo abierto: paradas con coordenadas, hechas y pendientes, y su rastro. */
export function toMapRoute(detail: LiveTripDetail | undefined): LiveMapRoute | null {
  if (!detail) return null;
  const origin = detail.origin && detail.origin.latitude != null && detail.origin.longitude != null
    ? { latitude: detail.origin.latitude, longitude: detail.origin.longitude, name: detail.origin.name ?? t("Origen") }
    : null;
  return {
    origin,
    stops: detail.stops
      .filter((stop) => stop.latitude != null && stop.longitude != null)
      .map((stop) => ({
        id: stop.stopId, sequence: stop.sequence, latitude: stop.latitude!, longitude: stop.longitude!,
        done: ["COMPLETED", "SKIPPED", "FAILED"].includes(stop.executionStatus),
        title: `${stop.sequence}. ${stop.name ?? ""}`,
      })),
    track: detail.track.map((point) => ({ latitude: point.latitude, longitude: point.longitude })),
  };
}



/**
 * «Detenido N min» (retroalimentación de viajes): el servidor solo manda los minutos cuando el camión
 * lleva 15 min o más quieto lejos de una parada en atención. `null` cuando no aplica.
 */
export function stoppedLabel(vehicle: { stoppedMinutes?: number | null }): string | null {
  const minutes = vehicle.stoppedMinutes;
  if (minutes === null || minutes === undefined || !Number.isFinite(minutes) || minutes <= 0) return null;
  return t("Detenido {{d}}", { d: fmtMinutes(minutes) });
}
