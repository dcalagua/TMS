import { apiRequest } from './httpClient'
import type { TripDetailView } from './planningApi'
import type { SequenceSource } from './routeOptimizationApi'
import type { Schemas } from './schemas'

/**
 * Replanificación del día (ADR-037). Espejo de `DynamicPlanningController`.
 *
 * Pedir una propuesta o las opciones no escribe nada; solo los `apply`, con la versión del viaje con
 * la que se calculó: un viaje que cambió entretanto se rechaza con 409.
 */

/** De dónde parte el cálculo: la parada donde está, su última posición, la última parada cerrada, el origen. */
export type VehicleStartSource = VehicleStartView['source']

/** El `EnRouteOptimizationView.Start` del backend, generado desde su contrato. `at`: desde cuándo puede seguir, ahora
 * o al terminar el servicio de la parada en la que está. */
export type VehicleStartView = Schemas['EnRouteOptimizationViewStart']

/** El `EnRouteOptimizationView.FixedStop` del backend: paradas que no se mueven (hechas o en curso). */
export type FixedStopView = Schemas['EnRouteOptimizationViewFixedStop']

/** El `EnRouteOptimizationView` del backend. `comparison` es la vista de ADR-034 con solo las paradas pendientes. */
export type EnRouteOptimizationView = Schemas['EnRouteOptimizationView']

export function proposeEnRoute(companyId: string, tripId: string, signal?: AbortSignal): Promise<EnRouteOptimizationView> {
  return apiRequest<EnRouteOptimizationView>(`/planning/trips/${tripId}/en-route-optimization`, {
    method: 'POST', companyId, signal,
  })
}

export function applyEnRoute(
  companyId: string, tripId: string,
  request: { pendingDestinationIds: string[]; version: number; source: SequenceSource },
): Promise<TripDetailView> {
  return apiRequest<TripDetailView>(`/planning/trips/${tripId}/en-route-optimization/apply`, {
    method: 'POST', companyId, body: request,
  })
}

/** Por qué un viaje no puede tomar el pedido, sean cuales sean sus cifras. */
export type InsertionBlockedReason = NonNullable<InsertionOption['blockedReason']>

/**
 * El `InsertionOptionsView.Option` del backend: un viaje de hoy y lo que le costaría el pedido urgente.
 *
 * - `requiresGoodsOnBoard`: en ruta, solo si la oficina confirma que la mercancía ya va en el vehículo.
 * - `truckDistanceKm`: en línea recta, desde donde está el camión ahora hasta el destino del pedido.
 */
export type InsertionOption = Schemas['InsertionOptionsViewOption']

/** Por qué el pedido no se puede insertar en ningún viaje de hoy. */
export type InsertionNotEligibleReason = NonNullable<InsertionOptionsView['notEligibleReason']>

/** El `InsertionOptionsView` del backend. */
export type InsertionOptionsView = Schemas['InsertionOptionsView']

export function fetchInsertionOptions(companyId: string, orderId: string, signal?: AbortSignal): Promise<InsertionOptionsView> {
  return apiRequest<InsertionOptionsView>(`/planning/orders/${orderId}/insertion-options`, {
    method: 'POST', companyId, signal,
  })
}

export function applyInsertion(
  companyId: string, orderId: string,
  request: { tripId: string; version: number; position: number; goodsOnBoard: boolean },
): Promise<TripDetailView> {
  return apiRequest<TripDetailView>(`/planning/orders/${orderId}/insertion-options/apply`, {
    method: 'POST', companyId, body: request,
  })
}
