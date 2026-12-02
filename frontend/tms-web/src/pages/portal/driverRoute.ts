import type { PortalRoute, ReorderBlocker, RouteStop } from "../../shared/api/driverRouteApi";
import { t } from "../../lib/i18n";

/**
 * Las reglas del «Mapa y orden» del conductor (ADR-045), sin React: qué paradas se mueven, cómo queda el
 * orden al subir o bajar una, y qué se le dice cuando no puede.
 */

/** La ruta del viaje en la caché de consultas. */
export const portalRouteKey = (companyId: string, tripId: string) => ["portal", "route", companyId, tripId] as const;

/** Las paradas fijas (ya atendidas, o donde está el camión) delante, y después las pendientes en `pendingOrder`. */
export function composeOrder(route: PortalRoute, pendingOrder: string[] | null): RouteStop[] {
  const fixed = route.stops.filter((stop) => !stop.movable);
  if (!pendingOrder) return route.stops;
  const byId = new Map(route.stops.map((stop) => [stop.stopId, stop]));
  const moved = pendingOrder.map((id) => byId.get(id)).filter((stop): stop is RouteStop => stop !== undefined);
  return [...fixed, ...moved];
}

/** Los ids de las paradas pendientes, en el orden de hoy. */
export function pendingIds(route: PortalRoute): string[] {
  return route.stops.filter((stop) => stop.movable).map((stop) => stop.stopId);
}

/** Sube (`-1`) o baja (`+1`) una parada pendiente. Un movimiento fuera de los extremos no cambia nada. */
export function moveStop(order: string[], stopId: string, direction: -1 | 1): string[] {
  const at = order.indexOf(stopId);
  const to = at + direction;
  if (at < 0 || to < 0 || to >= order.length) return order;
  const next = [...order];
  [next[at], next[to]] = [next[to], next[at]];
  return next;
}

export function sameOrder(a: string[], b: string[]): boolean {
  return a.length === b.length && a.every((id, index) => id === b[index]);
}

/** Por qué no se puede reordenar, en palabras del conductor. */
export function blockerText(blocker: ReorderBlocker): string {
  switch (blocker) {
    case "DISABLED":
      return t("En esta empresa sigues el orden de la oficina.");
    case "NOT_ON_ROAD":
      return t("El orden se puede cambiar cuando el viaje esté en ruta. Antes de salir, el orden es de la oficina.");
    case "FEWER_THAN_TWO_PENDING":
      return t("Queda una parada pendiente o ninguna: no hay nada que reordenar.");
    default:
      return t("Ahora no se puede cambiar el orden.");
  }
}

/** El color de un marcador según cómo va la parada. */
export type StopTone = "pending" | "here" | "done" | "failed" | "skipped";

export function stopTone(status: RouteStop["status"]): StopTone {
  switch (status) {
    case "ARRIVED":
    case "IN_SERVICE":
      return "here";
    case "COMPLETED":
      return "done";
    case "FAILED":
      return "failed";
    case "SKIPPED":
      return "skipped";
    default:
      return "pending";
  }
}

/** «12,4 km → 10,1 km (−2,3 km)». */
export function signed(value: number, format: (value: number) => string): string {
  if (value === 0) return format(0);
  return `${value > 0 ? "+" : "−"}${format(Math.abs(value))}`;
}
