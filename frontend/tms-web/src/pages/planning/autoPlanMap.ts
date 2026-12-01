import type { AutoPlanView } from "../../shared/api/planningApi";
import type { MapRoute } from "../../shared/maps/MultiRouteMap";
import { routeColor } from "./drivinComparison";

/**
 * La propuesta de la planificación automática como rutas de mapa: una por viaje, un color por
 * unidad, el origen primero y luego las paradas en el orden en que el motor las visitaría. Las
 * paradas sin coordenadas no se dibujan (siguen en la tabla); un viaje sin ninguna ubicada no
 * aparece en el mapa.
 */
export function proposalRoutes(plan: AutoPlanView): MapRoute[] {
  const origin: [number, number] | null = plan.origin ? [plan.origin.latitude, plan.origin.longitude] : null;
  return plan.proposed.flatMap((trip, index) => {
    const located = (trip.stops ?? []).filter((stop) => stop.latitude != null && stop.longitude != null);
    if (located.length === 0) return [];
    const points = located.map((stop) => [Number(stop.latitude), Number(stop.longitude)] as [number, number]);
    return [{
      id: `${trip.vehicleId}-${index}`,
      label: trip.vehicleCode ?? trip.vehicleId,
      color: routeColor(index),
      // MultiRouteMap trata el primer punto como el depósito: sin origen, se repite la primera parada.
      path: [origin ?? points[0], ...points],
      stopNames: located.map((stop) => [stop.name, stop.orderNumbers.join(", ")].filter(Boolean).join(" · ")),
    }];
  });
}
