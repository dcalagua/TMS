import type { EngineComparisonRow, SequenceStop } from "../../../shared/api/routeOptimizationApi";
import { t } from "../../../lib/i18n";

/** Mueve el elemento `from` a la posición `to`; devuelve un arreglo nuevo (o el mismo si no hay movimiento válido). */
export function moveItem<T>(items: T[], from: number, to: number): T[] {
  if (from === to || from < 0 || to < 0 || from >= items.length || to >= items.length) return items;
  const next = items.slice();
  const [moved] = next.splice(from, 1);
  next.splice(to, 0, moved);
  return next;
}

/** El nombre de una parada para la lista y el mapa. */
export function labelOf(stop: Pick<SequenceStop, "name" | "code">): string {
  return stop.name ?? stop.code ?? t("Destino");
}

/** El motor que planificó todo lo posible con menos kilómetros; los que dejan más pedidos fuera no compiten. */
export function bestByKm(rows: EngineComparisonRow[]): string | null {
  if (rows.length === 0) return null;
  const leastUnplanned = Math.min(...rows.map((row) => row.unplannedOrders));
  const candidates = rows.filter((row) => row.unplannedOrders === leastUnplanned && row.trips > 0);
  if (candidates.length === 0) return null;
  return candidates.reduce((best, row) => (row.totalDistanceKm < best.totalDistanceKm ? row : best)).engine;
}
