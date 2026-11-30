import { apiRequest } from './httpClient'
import type { TripDetailView } from './planningApi'
import type { SequenceOptimizationView, SequencePlace, SequencePlan, SequenceSource } from './routeOptimizationApi'

/**
 * Replanificación del día (ADR-037). Espejo de `DynamicPlanningController`.
 *
 * Pedir una propuesta o las opciones no escribe nada; solo los `apply`, con la versión del viaje con
 * la que se calculó: un viaje que cambió entretanto se rechaza con 409.
 */

/** De dónde parte el cálculo: la parada donde está, su última posición, la última parada cerrada, el origen. */
export type VehicleStartSource = 'AT_STOP' | 'LIVE_POSITION' | 'LAST_STOP' | 'ORIGIN' | 'PLANNED_DEPARTURE'

/** Espejo de `EnRouteOptimizationView.Start`. */
export interface VehicleStartView {
  source: VehicleStartSource
  latitude: number | null
  longitude: number | null
  label: string | null
  /** Desde cuándo puede seguir: ahora, o al terminar el servicio de la parada en la que está. */
  at: string
  positionRecordedAt: string | null
}

/** Espejo de `EnRouteOptimizationView.FixedStop`: paradas que no se mueven (hechas o en curso). */
export interface FixedStopView {
  sequence: number
  destinationId: string
  code: string | null
  name: string | null
  executionStatus: string
}

/** Espejo de `EnRouteOptimizationView`. `comparison` es la vista de ADR-034 con solo las paradas pendientes. */
export interface EnRouteOptimizationView {
  comparison: SequenceOptimizationView
  start: VehicleStartView
  fixedStops: FixedStopView[]
  pendingDestinationIds: string[]
  windowsAtRiskBefore: number
  windowsAtRiskAfter: number
}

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
export type InsertionBlockedReason =
  | 'CAPACITY' | 'UNIT_TOO_TALL' | 'TRUCK_LOADED' | 'DESTINATION_ALREADY_SERVED' | 'RUN_CLOSED' | 'TRIP_CLOSED'

/** Espejo de `InsertionOptionsView.Option`: un viaje de hoy y lo que le costaría el pedido urgente. */
export interface InsertionOption {
  rank: number
  tripId: string
  shipmentNumber: string
  tripStatus: string
  tripVersion: number
  vehiclePlate: string | null
  carrierName: string | null
  onRoad: boolean
  feasible: boolean
  blockedReason: InsertionBlockedReason | null
  /** En ruta: solo si la oficina confirma que la mercancía ya va en el vehículo. */
  requiresGoodsOnBoard: boolean
  position: number
  insertAfter: string | null
  joinsExistingStop: boolean
  addedKm: number | null
  addedMinutes: number | null
  newEtaArrivalAt: string | null
  newStopMissesWindow: boolean
  windowsAtRiskBefore: number
  windowsAtRiskAfter: number
  capacityBinding: string | null
  capacityUsedPercentAfter: number | null
  /** En línea recta, desde donde está el camión ahora hasta el destino del pedido. */
  truckDistanceKm: number | null
  truck: VehicleStartView
  provenance: 'ROAD' | 'ESTIMATE' | 'NONE'
  before: SequencePlan
  after: SequencePlan
}

export type InsertionNotEligibleReason = 'NOT_RELEASED' | 'NOT_TODAY' | 'ALREADY_PLANNED'

/** Espejo de `InsertionOptionsView`. */
export interface InsertionOptionsView {
  orderId: string
  orderNumber: string
  customerName: string | null
  priority: string
  serviceDate: string
  destination: SequencePlace | null
  windowStart: string | null
  windowEnd: string | null
  weightKg: number
  volumeM3: number
  pallets: number
  eligible: boolean
  notEligibleReason: InsertionNotEligibleReason | null
  tripsConsidered: number
  tripsMeasured: number
  options: InsertionOption[]
}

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
