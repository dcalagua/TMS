import { apiRequest } from './httpClient'
import type { PageResponse } from './pageResponse'
import type { Schemas } from './schemas'

/** The backend's `RouteView` record, generated from its contract - the list-row shape (a stop count, not the
 * stops themselves; see `RouteView.java`'s class comment for why list and detail differ). */
export type RouteView = Schemas['RouteView']

/** The backend's `RouteDetailView.RouteStopView` record, generated from its contract.
 *
 * Service time arrives three ways because the editor shows all three: what this stop overrides
 * (`serviceTimeOverrideMinutes`, null when it overrides nothing), what it would inherit
 * (`destinationServiceTimeMinutes`, used as the field's placeholder), and what actually applies
 * (`effectiveServiceTimeMinutes`). Never recompute the third here - the backend owns that rule. */
export type RouteStopView = Schemas['RouteDetailViewRouteStopView']

/** The backend's `RouteDetailView` record, generated from its contract - returned by
 * get/create/update/activate/deactivate. */
export type RouteDetailView = Schemas['RouteDetailView']

/** Mirrors the backend's `RouteRequest.RouteStopRequest` record. Omit
 * `serviceTimeOverrideMinutes` to inherit the destination location's service time; `0` is a real
 * override (a drop-and-go stop), not a synonym for omitting it. */
export interface RouteStopRequest {
  destinationId: string
  serviceTimeOverrideMinutes?: number | null
}

/** Mirrors the backend's `RouteRequest` record - shared shape for create and update.
 * `stops` order IS the stop sequence; the server assigns 1..N from array order. The whole list is
 * sent every time, not a delta, so a stop re-sent without an override loses the one it had. */
export interface RouteRequest {
  code: string
  name: string
  originId: string
  zoneId?: string | null
  frequencyId?: string | null
  referenceDistanceKm?: number | null
  referenceDurationMinutes?: number | null
  stops: RouteStopRequest[]
}

export interface RouteListParams {
  companyId: string
  page?: number
  size?: number
  sort?: string
  code?: string
  name?: string
  originId?: string
  zoneId?: string
  active?: boolean
  signal?: AbortSignal
}

export function fetchRoutes(params: RouteListParams): Promise<PageResponse<RouteView>> {
  const { companyId, signal, ...query } = params
  return apiRequest<PageResponse<RouteView>>('/masterdata/routes', { companyId, signal, query })
}

export function fetchRoute(companyId: string, id: string, signal?: AbortSignal): Promise<RouteDetailView> {
  return apiRequest<RouteDetailView>(`/masterdata/routes/${id}`, { companyId, signal })
}

export function createRoute(companyId: string, request: RouteRequest): Promise<RouteDetailView> {
  return apiRequest<RouteDetailView>('/masterdata/routes', { method: 'POST', companyId, body: request })
}

export function updateRoute(companyId: string, id: string, request: RouteRequest): Promise<RouteDetailView> {
  return apiRequest<RouteDetailView>(`/masterdata/routes/${id}`, { method: 'PUT', companyId, body: request })
}

/** Mirrors `RouteStopOptimizationRequest`: el origen y las paradas tal como están ahora en el formulario. */
export interface RouteStopOptimizationRequest {
  originId: string
  destinationIds: string[]
}

/**
 * The backend's `RouteStopOptimizationView` record (ADR-030), generated from its contract: el orden que propone
 * el asistente de IA, medido contra el actual con la misma matriz de distancias. Es una propuesta: no se guardó
 * nada. `destinationIds` trae todas las paradas pedidas, una vez cada una, en el orden propuesto; las distancias
 * van del origen a la última parada (el regreso no cuenta); `estimated` dice si alguna es una estimación por
 * coordenadas (sin proveedor de rutas, siempre); `rationale` es la explicación del modelo, en español, con las
 * paradas por su número en el orden actual.
 */
export type RouteStopOptimizationView = Schemas['RouteStopOptimizationView']

/**
 * Las paradas sin coordenadas (y el origen) se rechazan con `missing-coordinates`; sin API key o con la
 * IA apagada para la instalación o la empresa, `feature-not-configured`; con el cupo diario de IA
 * gastado, `rate-limited` (ADR-035).
 */
export function optimizeRouteStops(
  companyId: string, request: RouteStopOptimizationRequest,
): Promise<RouteStopOptimizationView> {
  return apiRequest<RouteStopOptimizationView>('/masterdata/routes/optimize-stops', {
    method: 'POST', companyId, body: request,
  })
}

export function activateRoute(companyId: string, id: string): Promise<RouteDetailView> {
  return apiRequest<RouteDetailView>(`/masterdata/routes/${id}/activate`, { method: 'POST', companyId })
}

export function deactivateRoute(companyId: string, id: string): Promise<RouteDetailView> {
  return apiRequest<RouteDetailView>(`/masterdata/routes/${id}/deactivate`, { method: 'POST', companyId })
}
