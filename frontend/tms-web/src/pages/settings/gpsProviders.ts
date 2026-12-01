import type { StatusTone } from "../../theme";
import type { GpsConnection, GpsDevice, GpsProvider, GpsVehicleOption } from "../../shared/api/gpsProvidersApi";

/** Texto y reglas de «Proveedores GPS» (V85), aparte de los componentes para poder probarlos solos. */

export const GPS_PROVIDERS: GpsProvider[] = ["GEOTAB", "WIALON", "GENERIC_WEBHOOK"];

export function providerName(provider: GpsProvider): string {
  switch (provider) {
    case "GEOTAB": return "Geotab";
    case "WIALON": return "Wialon";
    default: return "Webhook genérico";
  }
}

export function providerHelp(provider: GpsProvider): string {
  switch (provider) {
    case "GEOTAB": return "MyGeotab: TMS consulta la flota con un usuario de servicio de la base de datos.";
    case "WIALON": return "Wialon (Gurtam) o tu proveedor local que lo usa por debajo: TMS consulta con un token de API.";
    default: return "Para Sitrack, Wisetrack, Tracktec u otro GPS: el proveedor envía las posiciones firmadas a una URL de TMS.";
  }
}

/** El estado de la conexión en una frase y un color: lo primero que mira quien abre la pantalla. */
export function connectionState(connection: GpsConnection, now: Date = new Date()): { label: string; tone: StatusTone } {
  if (!connection.enabled) return { label: "Desactivada", tone: "neutral" };
  if (!connection.polled) {
    return connection.lastReceivedAt
      ? { label: "Recibiendo", tone: "done" }
      : { label: "Esperando el primer envío", tone: "open" };
  }
  if (!connection.pollingEnabled) return { label: "Consulta apagada en este servidor", tone: "neutral" };
  if (connection.circuitOpenUntil && new Date(connection.circuitOpenUntil) > now) {
    return { label: "En pausa por fallos", tone: "overdue" };
  }
  switch (connection.lastPollStatus) {
    case "OK": return { label: "Conectada", tone: "done" };
    case "AUTH_FAILED": return { label: "Credenciales rechazadas", tone: "overdue" };
    case "RATE_LIMITED": return { label: "Límite del proveedor", tone: "inProgress" };
    case "FAILED": return { label: "Con errores", tone: "overdue" };
    case "SKIPPED_SUSPENDED": return { label: "Organización suspendida", tone: "neutral" };
    default: return { label: "Pendiente de la primera consulta", tone: "open" };
  }
}

/** Nombre legible de un intervalo de consulta. */
export function intervalLabel(seconds: number): string {
  if (seconds < 60) return `${seconds} s`;
  if (seconds % 60 === 0) return `${seconds / 60} min`;
  return `${Math.floor(seconds / 60)} min ${seconds % 60} s`;
}

export const POLL_INTERVALS = [30, 60, 120, 300, 600];

/**
 * La URL completa a la que el proveedor envía. El backend da la ruta (`/integration/v1/gps/{id}/positions`);
 * la base es la de la API de integración de este despliegue (`integrationBaseUrl()`).
 */
export function webhookUrl(path: string | null, integrationBase: string): string {
  if (!path) return "";
  return `${integrationBase.replace(/\/+$/, "")}${path.replace(/^\/integration\/v1/, "")}`;
}

/** «ABC-123» → «ABC123»: así se comparan las placas al buscar. */
export function normalisePlate(value: string | null | undefined): string {
  return (value ?? "").toUpperCase().replace(/[^A-Z0-9]/g, "");
}

export function vehicleLabel(vehicle: GpsVehicleOption): string {
  return `${vehicle.licensePlate} · ${vehicle.code}`;
}

/**
 * «Auto-asignar»: a cada dispositivo sin vehículo le pone la sugerencia del servidor, si ese vehículo no
 * está ya tomado por otro dispositivo. Devuelve el nuevo mapa y cuántos asignó.
 */
export function autoAssign(devices: GpsDevice[], current: Record<string, string | null>): {
  next: Record<string, string | null>; assigned: number;
} {
  const next = { ...current };
  const taken = new Set(Object.values(next).filter((value): value is string => !!value));
  let assigned = 0;
  for (const device of devices) {
    const suggestion = device.suggestedVehicleId;
    if (!next[device.externalDeviceId] && suggestion && !taken.has(suggestion)) {
      next[device.externalDeviceId] = suggestion;
      taken.add(suggestion);
      assigned += 1;
    }
  }
  return { next, assigned };
}

/** Un vehículo no puede ir en dos dispositivos de la misma conexión. */
export function duplicateVehicles(mapping: Record<string, string | null>): string[] {
  const seen = new Set<string>();
  const duplicated = new Set<string>();
  for (const vehicleId of Object.values(mapping)) {
    if (!vehicleId) continue;
    if (seen.has(vehicleId)) duplicated.add(vehicleId);
    seen.add(vehicleId);
  }
  return [...duplicated];
}
